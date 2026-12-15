"use client";

import { createContext, useContext, useState, useEffect, ReactNode, useMemo } from "react";
import { SavedResult, SavedSession, ResultsManager } from "@/lib/results-manager";
import { resultsDB } from "@/lib/results-database";
import MatchProgress from "./MatchProgress";
import StoryReader from "./StoryReader";
import { trackResultsFileLoaded, trackResultsFileSaved } from "@/lib/analytics";

type ResultsContextType = {
  favorites: number[];
  toggleFavorite: (id: number) => void;
  matchUpload: (data: Map<string,string>) => void;
  reflections: string;
  openStory: (mode: "first" | "book") => void;
  savedResults: SavedResult[];
  resultsVersion: number; // Increments when results change - more efficient than array length
  addResult: (result: SavedResult) => Promise<void>;
  addResultsBatch: (results: SavedResult[]) => Promise<void>;
  removeResult: (studyId: number) => Promise<void>;
  clearResults: () => Promise<void>;
  saveToFile: (genotypeSize?: number, genotypeHash?: string) => void;
  loadFromFile: (currentFileHash?: string | null) => Promise<void>;
  restoreResults: (results: SavedResult[], reflections?: string, favorites?: number[]) => Promise<void>;
  hasResult: (studyId: number) => boolean;
  getResult: (studyId: number) => SavedResult | undefined;
  getResultByGwasId: (gwasId: string) => SavedResult | undefined;
  setOnResultsLoadedCallback: (callback: () => void) => void;
  // SQL query methods for advanced analysis
  queryByRiskLevel: (level: 'increased' | 'decreased' | 'neutral') => Promise<SavedResult[]>;
  queryByTraitPattern: (pattern: string) => Promise<SavedResult[]>;
  queryByRiskScoreRange: (min: number, max: number) => Promise<SavedResult[]>;
  getTopRisks: (limit?: number) => Promise<SavedResult[]>;
  getProtectiveVariants: (limit?: number) => Promise<SavedResult[]>;
  getTopResultsByEffect: (limit: number, excludeGwasId?: string) => Promise<SavedResult[]>;
  getTopResultsByRelevance: (query: string, limit: number, excludeGwasId?: string) => Promise<SavedResult[]>;
  getTraitCategories: () => Promise<Array<{ trait: string; count: number }>>;
  getRiskStatistics: () => Promise<any>;
  executeQuery: (sql: string, params?: any[]) => Promise<any[]>;
};

const ResultsContext = createContext<ResultsContextType | null>(null);
const RESULTS_SESSION_FLAG = "monadic_results_session_started";

function markResultsSessionStarted() {
  if (typeof window === "undefined") return;
  sessionStorage.setItem(RESULTS_SESSION_FLAG, "true");
}

function clearResultsSessionFlag() {
  if (typeof window === "undefined") return;
  sessionStorage.removeItem(RESULTS_SESSION_FLAG);
}

export function ResultsProvider({ children }: { children: ReactNode }) {
  // SECURITY: Results stored in memory (SQL.js in-memory database), cleared on session end.
  // The only persisted copy is the encrypted on-device vault, written when the user clicks Save.
  const [favorites, setFavorites] = useState<number[]>([]);
  const [matching, setMatching] = useState<{ message: string; done?: boolean; cancel?: () => void } | null>(null);
  const [reflections, setReflections] = useState("");
  const [story, setStory] = useState<"auto" | "first" | "book" | null>(null);
  const [savedResults, setSavedResults] = useState<SavedResult[]>([]);
  const [resultsVersion, setResultsVersion] = useState(0);
  const [onResultsLoaded, setOnResultsLoaded] = useState<(() => void) | undefined>();
  const [dbInitialized, setDbInitialized] = useState(false);

  // Initialize SQL database on mount
  useEffect(() => {
    resultsDB.initialize().then(() => {
      setDbInitialized(true);
      console.log('Results database initialized');
    });
  }, []);

  // Sync state array with database for React rendering
  const syncFromDatabase = async (savedReflections = "") => {
    const results = await resultsDB.getAllResults();
    setReflections(savedReflections);
    setSavedResults(results);
    setResultsVersion(v => v + 1); // Increment version for efficient change detection
  };

  const addResult = async (result: SavedResult) => {
    await resultsDB.insertResult(result);
    markResultsSessionStarted();
    await syncFromDatabase();
  };

  const addResultsBatch = async (results: SavedResult[]) => {
    await resultsDB.insertResultsBatch(results);
    if (results.length > 0) markResultsSessionStarted();
    await syncFromDatabase();
    if (!savedResults.length && results.length) setStory("auto");
  };

  const removeResult = async (studyId: number) => {
    await resultsDB.removeResult(studyId);
    setFavorites(ids => ids.filter(id => id !== studyId));
    await syncFromDatabase();
  };

  const clearResults = async () => {
    await resultsDB.clear();
    setReflections("");
    setFavorites([]);
    setStory(null);
    setSavedResults([]);
    clearResultsSessionFlag();
  };

  const saveToFile = async (genotypeSize?: number, genotypeHash?: string) => {
    const session: SavedSession = {
      fileName: `monadic_dna_explorer_results_${new Date().toISOString().split('T')[0]}`,
      createdDate: new Date().toISOString(),
      totalVariants: genotypeSize || 0,
      genotypeFileHash: genotypeHash,
      results: savedResults
    };

    ResultsManager.saveResultsToFile(session);

    // Track results file save
    trackResultsFileSaved(savedResults.length);
  };

  // Replaces in-memory results, used by file load and by the on-device vault
  const restoreResults = async (results: SavedResult[], savedReflections = "", savedFavorites: number[] = []) => {
    await resultsDB.clear();
    await resultsDB.insertResultsBatch(results);
    if (results.length > 0) markResultsSessionStarted();
    await syncFromDatabase(savedReflections);
    setFavorites(savedFavorites);

    if (onResultsLoaded) {
      onResultsLoaded();
    }
  };

  // Only an explicit file upload starts matching. Unlocking a vault restores its own results.
  const matchUpload = async (data: Map<string,string>) => {
    const controller = new AbortController();
    const cancel = () => {
      controller.abort();
      setMatching(null);
    };
    setMatching({ cancel, message: "Opening the research catalog…" });
    try {
      await clearResults();
      const { runAllAnalysisIndexed } = await import("@/lib/run-all-indexed");
      const matches = await runAllAnalysisIndexed(data, progress => {
        if (controller.signal.aborted) return;
        setMatching({ cancel, message: progress.phase === "analyzing" || progress.phase === "complete"
          ? `Matching your DNA locally. ${progress.matchCount.toLocaleString()} matches so far.`
          : "Preparing the research catalog. Your DNA stays in this browser." });
      }, () => false, controller.signal);
      if (controller.signal.aborted) return;
      if (!matches.length) {
        setMatching({ message: "The catalog found no matches for this file.", done: true });
        return;
      }
      setMatching({ message: "Preparing your discoveries…" });
      await restoreResults(matches);
      setMatching(null);
      setStory("first");
    } catch {
      if (controller.signal.aborted) return;
      setMatching({ message: "Matching couldn’t finish. Your file is loaded. Use Run All to try again.", done: true });
    }
  };

  const loadFromFile = async (currentFileHash?: string | null) => {
    try {
      const session = await ResultsManager.loadResultsFromFile();

      // Validate that results file matches current DNA file
      if (currentFileHash && session.genotypeFileHash && session.genotypeFileHash !== currentFileHash) {
        const proceed = window.confirm(
          '⚠️ Warning: This results file appears to be from a different DNA file.\n\n' +
          'Loading these results may show incorrect genetic information.\n\n' +
          'Do you want to continue anyway?'
        );

        if (!proceed) {
          throw new Error('Results file does not match current DNA file');
        }
      }

      await restoreResults(session.results);
      if (session.results.length) setStory("auto");

      // Track results file load
      trackResultsFileLoaded(session.results.length);
    } catch (error) {
      console.error('Failed to load results:', error);
      throw error;
    }
  };

  const resultIndex=useMemo(()=>new Map(savedResults.map(result=>[result.studyId,result])),[savedResults]);
  const hasResult=(studyId:number)=>resultIndex.has(studyId);
  const getResult=(studyId:number)=>resultIndex.get(studyId);

  const getResultByGwasId = (gwasId: string) => {
    // Use synchronous lookup from state for performance
    return savedResults.find(r => r.gwasId === gwasId);
  };

  return (
    <ResultsContext.Provider value={{
      savedResults,
      favorites,
      toggleFavorite: id => setFavorites(ids => ids.includes(id) ? ids.filter(value => value !== id) : [...ids, id]),
      matchUpload,
      reflections,
      openStory: setStory,
      resultsVersion,
      addResult,
      addResultsBatch,
      removeResult,
      clearResults,
      saveToFile,
      loadFromFile,
      restoreResults,
      hasResult,
      getResult,
      getResultByGwasId,
      setOnResultsLoadedCallback: (callback: () => void) => setOnResultsLoaded(() => callback),
      // SQL query methods for advanced analysis
      queryByRiskLevel: resultsDB.queryByRiskLevel.bind(resultsDB),
      queryByTraitPattern: resultsDB.queryByTraitPattern.bind(resultsDB),
      queryByRiskScoreRange: resultsDB.queryByRiskScoreRange.bind(resultsDB),
      getTopRisks: resultsDB.getTopRisks.bind(resultsDB),
      getProtectiveVariants: resultsDB.getProtectiveVariants.bind(resultsDB),
      getTopResultsByEffect: resultsDB.getTopResultsByEffect.bind(resultsDB),
      getTopResultsByRelevance: resultsDB.getTopResultsByRelevance.bind(resultsDB),
      getTraitCategories: resultsDB.getTraitCategories.bind(resultsDB),
      getRiskStatistics: resultsDB.getRiskStatistics.bind(resultsDB),
      executeQuery: resultsDB.executeQuery.bind(resultsDB),
    }}>
      {children}
      {matching && <MatchProgress {...matching} close={() => setMatching(null)} />}
      {savedResults.length > 0 && (
        <StoryReader key={resultsVersion} mode={story} results={savedResults} close={() => setStory(null)}
          reflections={reflections} saveReflections={setReflections} />
      )}
    </ResultsContext.Provider>
  );
}

export function useResults() {
  const context = useContext(ResultsContext);
  if (!context) {
    throw new Error('useResults must be used within ResultsProvider');
  }
  return context;
}
