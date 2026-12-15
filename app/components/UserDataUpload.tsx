"use client";

import { useState, useRef, createContext, useContext, useCallback, useEffect } from "react";
import { useResults } from "./ResultsContext";
import { coreCall } from "@/lib/core";
import { GenotypeData, detectAndParseGenotypeFile, validateFileSize, validateFileFormat } from "@/lib/genotype-parser";
import { calculateFileHash } from "@/lib/file-hash";
import { GenotypeSnapshot } from "@/lib/vault-snapshots";
import {
  trackFileCleared,
  trackGenotypeParseStarted,
  trackGenotypeParseSucceeded,
  trackGenotypeFileLoaded,
  trackGenotypeFileUploadFailed,
  trackGenotypeFileUploadStarted,
  trackProviderGuideClicked,
  trackUploadPickerOpened,
} from "@/lib/analytics";

type GenotypeContextType = {
  genotypeData: Map<string, string> | null;
  uploadGenotype: (file: File, source?: string, onParsed?: (data: Map<string,string>, commit: () => void) => void) => Promise<boolean>;
  clearGenotype: () => void;
  isUploaded: boolean;
  isLoading: boolean;
  error: string | null;
  setOnDataLoadedCallback: (callback: (() => void) | null) => void;
  fileHash: string | null;
  originalFileName: string | null;
  originalFileSize: number | null;
  detectedFormat: string | null;
  fileExtension: string | null;
  getGenotypeSnapshot: () => GenotypeSnapshot | null;
  restoreGenotype: (snapshot: GenotypeSnapshot) => void;
};

const GenotypeContext = createContext<GenotypeContextType | null>(null);

const MAX_TEXT_FILE_SIZE_MB = 100;
const MAX_GZIP_FILE_SIZE_MB = 150;

function getUploadSizeLimitMB(file: File, fileExtension: string): number {
  return fileExtension === "gz" ? MAX_GZIP_FILE_SIZE_MB : MAX_TEXT_FILE_SIZE_MB;
}

async function readTextFromFile(file: File, fileExtension: string): Promise<string> {
  if (fileExtension !== "gz") return file.text();
  const bytes = new Uint8Array(await file.arrayBuffer());
  const chunks: string[] = [];
  for (let i = 0; i < bytes.length; i += 32768) chunks.push(String.fromCharCode(...bytes.subarray(i, i + 32768)));
  return coreCall("decode_file", { bytes: btoa(chunks.join("")) });
}

export function GenotypeProvider({ children }: { children: React.ReactNode }) {
  const [genotypeData, setGenotypeData] = useState<Map<string, string> | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const onDataLoadedRef = useRef<(() => void) | null>(null);
  const [fileHash, setFileHash] = useState<string | null>(null);
  const [originalFileName, setOriginalFileName] = useState<string | null>(null);
  const [originalFileSize, setOriginalFileSize] = useState<number | null>(null);
  const [detectedFormat, setDetectedFormat] = useState<string | null>(null);
  const [storedFileExtension, setStoredFileExtension] = useState<string | null>(null);

  const applyGenotype = (snapshot: GenotypeSnapshot) => {
    setGenotypeData(snapshot.data);
    setFileHash(snapshot.fileHash);
    setOriginalFileName(snapshot.originalFileName);
    setOriginalFileSize(snapshot.originalFileSize);
    setDetectedFormat(snapshot.detectedFormat);
    setStoredFileExtension(snapshot.fileExtension);

    if (onDataLoadedRef.current) {
      onDataLoadedRef.current();
    }
  };

  const uploadGenotype = async (file: File, source: string = 'unknown', onParsed?: (data: Map<string,string>, commit: () => void) => void) => {
    const dotIdx = file.name.lastIndexOf('.');
    const fileExtension = dotIdx !== -1 ? file.name.slice(dotIdx + 1).toLowerCase() : '';

    setIsLoading(true);
    setError(null);
    trackGenotypeFileUploadStarted(source);

    try {
      const maxSizeMB = getUploadSizeLimitMB(file, fileExtension);
      if (!validateFileSize(file, maxSizeMB)) {
        const sizeKind = fileExtension === "gz" ? "compressed" : "raw";
        throw new Error(`File too large. Maximum ${sizeKind} size is ${maxSizeMB}MB.`);
      }

      if (!validateFileFormat(file)) {
        throw new Error('Unsupported file type. Please upload a .txt, .tsv, .csv, or .gz file exported from 23andMe, AncestryDNA, MyHeritage, FTDNA, LivingDNA, or a compatible provider.');
      }

      const fileContent = await readTextFromFile(file, fileExtension);
      const hash = calculateFileHash(fileContent);

      trackGenotypeParseStarted(source, fileExtension);
      const parseResult = detectAndParseGenotypeFile(fileContent);

      if (!parseResult.success) {
        const reason = parseResult.error || 'Failed to parse genotype data';
        console.error('[Upload] Parse failed', { file: file.name, ext: fileExtension, reason });
        throw new Error(reason);
      }

      const genotypeMap = new Map<string, string>();
      parseResult.data!.forEach((variant: GenotypeData) => {
        genotypeMap.set(variant.rsid, variant.genotype);
      });

      trackGenotypeParseSucceeded(source, parseResult.detectedFormat, genotypeMap.size);
      trackGenotypeFileLoaded(file.size, genotypeMap.size, source, parseResult.detectedFormat, fileExtension);

      const commit = () => applyGenotype({
        data: genotypeMap,
        fileHash: hash,
        originalFileName: file.name,
        originalFileSize: file.size,
        detectedFormat: parseResult.detectedFormat || null,
        fileExtension: fileExtension || null,
      });
      if (onParsed) onParsed(genotypeMap, commit);
      else commit();
      return true;
    } catch (err) {
      const errorMessage = err instanceof Error ? err.message : 'Upload failed';
      console.error('[Upload] Failed', { file: file.name, ext: fileExtension, source, reason: errorMessage });
      setError(errorMessage);
      trackGenotypeFileUploadFailed(source, errorMessage, fileExtension);
      return false;
    } finally {
      setIsLoading(false);
    }
  };

  const clearGenotype = () => {
    setGenotypeData(null);
    setError(null);
    setFileHash(null);
    setOriginalFileName(null);
    setOriginalFileSize(null);
    setDetectedFormat(null);
    setStoredFileExtension(null);
    trackFileCleared();
  };

  const getGenotypeSnapshot = (): GenotypeSnapshot | null => {
    if (!genotypeData) return null;
    return {
      data: genotypeData,
      fileHash,
      originalFileName,
      originalFileSize,
      detectedFormat,
      fileExtension: storedFileExtension,
    };
  };

  const setOnDataLoadedCallback = useCallback((cb: (() => void) | null) => {
    // Store the callback in a ref to avoid render-phase state updates
    onDataLoadedRef.current = cb;
  }, []);

  return (
    <GenotypeContext.Provider value={{
      genotypeData,
      uploadGenotype,
      clearGenotype,
      isUploaded: !!genotypeData,
      isLoading,
      error,
      setOnDataLoadedCallback,
      fileHash,
      originalFileName,
      originalFileSize,
      detectedFormat,
      fileExtension: storedFileExtension,
      getGenotypeSnapshot,
      restoreGenotype: applyGenotype,
    }}>
      {children}
    </GenotypeContext.Provider>
  );
}

export function useGenotype() {
  const context = useContext(GenotypeContext);
  if (!context) {
    throw new Error('useGenotype must be used within GenotypeProvider');
  }
  return context;
}

export default function UserDataUpload() {
  const { matchUpload, savedResults } = useResults();
  const {
    uploadGenotype,
    clearGenotype,
    isUploaded,
    isLoading,
    error,
    genotypeData,
    originalFileName,
    originalFileSize,
    detectedFormat,
  } = useGenotype();
  const fileInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const openFilePicker = (event: Event) => {
      if (!isLoading) {
        const source = event instanceof CustomEvent && typeof event.detail?.source === 'string'
          ? event.detail.source
          : 'menu_upload';
        trackUploadPickerOpened(source);
        fileInputRef.current?.click();
      }
    };

    window.addEventListener('openDNAUploadPicker', openFilePicker);
    window.addEventListener('triggerDNAUpload', openFilePicker);

    return () => {
      window.removeEventListener('openDNAUploadPicker', openFilePicker);
      window.removeEventListener('triggerDNAUpload', openFilePicker);
    };
  }, [isLoading]);

  const formatFileSize = (bytes: number | null) => {
    if (!bytes) return null;
    if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  };

  const handleFileSelect = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    if (!file) return;

    if (savedResults.length && !window.confirm("Matching this file will replace your current results and Favorites in this tab. Continue?")) {
      event.target.value = "";
      return;
    }
    await uploadGenotype(file, 'menu_upload', matchUpload);

    // Reset file input
    if (fileInputRef.current) {
      fileInputRef.current.value = '';
    }
  };

  const picker = (
    <input
      ref={fileInputRef}
      type="file"
      accept=".txt,.tsv,.csv,.gz"
      onChange={handleFileSelect}
      className="genotype-file-input"
      id="genotype-upload"
      disabled={isLoading}
    />
  );

  if (isUploaded) {
    const fileSizeLabel = formatFileSize(originalFileSize);
    return (
      <div className="genotype-status">
        <div className="genotype-status-main">
          <span className="genotype-indicator">
            DNA file loaded
          </span>
          <span className="genotype-status-detail">
            {genotypeData?.size.toLocaleString()} variants parsed
            {detectedFormat ? ` from ${detectedFormat}` : ""}
            {fileSizeLabel ? `, ${fileSizeLabel}` : ""}
          </span>
          {originalFileName && (
            <span className="genotype-status-file">{originalFileName}</span>
          )}
          <span className="genotype-status-privacy">The raw file stayed in this browser.</span>
        </div>
        {picker}
        <button className="genotype-clear" disabled={isLoading} onClick={() => fileInputRef.current?.click()}>
          {isLoading ? "Reading file…" : "Replace file"}
        </button>
        {error && <div className="genotype-error">{error}</div>}
        <button
          className="genotype-clear"
          onClick={clearGenotype}
          title="Clear your personal data"
        >
          Clear
        </button>
      </div>
    );
  }

  return (
    <div className="genotype-upload">
      {picker}
      <label htmlFor="genotype-upload" className={`genotype-upload-label ${isLoading ? 'loading' : ''}`}>
        {isLoading ? 'Analyzing your genetic map...' : 'Choose File to Upload'}
      </label>
      <p className="upload-format-hint">23andMe, AncestryDNA, MyHeritage, FTDNA, LivingDNA, and more. Compressed .gz files supported.</p>
      <div className="provider-guide-row" aria-label="Raw DNA download guides">
        <a href="https://monadicdna.com/guide/23andme" target="_blank" rel="noopener noreferrer" onClick={() => trackProviderGuideClicked("23andme", "upload")}>23andMe</a>
        <a href="https://monadicdna.com/guide/ancestry" target="_blank" rel="noopener noreferrer" onClick={() => trackProviderGuideClicked("ancestry", "upload")}>AncestryDNA</a>
        <a href="https://monadicdna.com/guide/myheritage" target="_blank" rel="noopener noreferrer" onClick={() => trackProviderGuideClicked("myheritage", "upload")}>MyHeritage</a>
        <a href="https://monadicdna.com/guide/ftdna" target="_blank" rel="noopener noreferrer" onClick={() => trackProviderGuideClicked("ftdna", "upload")}>FTDNA</a>
        <a href="https://monadicdna.com/guide/livingdna" target="_blank" rel="noopener noreferrer" onClick={() => trackProviderGuideClicked("livingdna", "upload")}>LivingDNA</a>
      </div>
      {error && (
        <div className="genotype-error">
          {error}
        </div>
      )}
      <div className="sample-data-section">
        <div className="divider">
          <span>or</span>
        </div>
        <a
          href="https://drive.google.com/file/d/1WK3zZbqmu3_m6LvoQCylyIbWBkoO5pGI/view?usp=sharing"
          target="_blank"
          rel="noopener noreferrer"
          className="sample-file-link"
          title="Download a sample DNA file to try out the app"
        >
          Download Sample Data
        </a>
        <p className="sample-description">Try the app with an anonymized sample dataset if you do not have your own DNA file yet.</p>
      </div>
    </div>
  );
}
