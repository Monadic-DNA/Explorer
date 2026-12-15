"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { FavoriteButton } from "./Favorites";
import SaveToDeviceButton from "./SaveToDeviceButton";
import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { coreCall } from "@/lib/core";
import type { LLMMessage } from "@/lib/llm-client";
import { hasValidPromoAccess } from "@/lib/promo-access";
import type { SavedResult } from "@/lib/results-manager";
import { planStory, restoreReflections, serializeReflections, type Book, type Finding, type Chapter } from "@/lib/story";
import { useAuth } from "./AuthProvider";

function Scene({ name }: { name: string }) {
  return <Image loading="eager" unoptimized src={`/vault/story-${name}.svg`} width={400} height={240} alt="" />;
}

function Match({ item, close }: { item: Finding; close?: () => void }) {
  return <article>
    <h3>{item.name}</h3>
    <p>{item.finding}</p>
    <small>{[item.evidence, item.accession, item.p && "p " + item.p].filter(Boolean).join(" · ")}</small>
    {close && <FavoriteButton id={item.id} />}
    {close && <Link href={`/study/${item.id}`} prefetch={false} onClick={close}>Explore this match ↗</Link>}
  </article>;
}

function ChapterPage({ chapter, index, close }: { chapter: Chapter; index: number; close?: () => void }) {
  return <section className="story-chapter">
    <Scene name={chapter.items[0].scene} />
    <small>CHAPTER {index + 1}</small>
    <h2>{chapter.title}</h2>
    <p>{chapter.opening}</p>
    <p>{chapter.bridge}</p>
    {chapter.items.map(item => <Match key={item.id} item={item} close={close} />)}
    <blockquote>{chapter.question}</blockquote>
  </section>;
}

function PrintBook({ book, name }: { book: Book; name: string }) {
  return createPortal(<div className="story-print">
    <header>
      <small>MONADIC DNA</small>
      <h1>My DNA Story</h1>
      {name.trim() && <p>For {name.trim()}</p>}
      <Scene name="library" />
      <p>These research associations cannot predict your health or diagnose a condition.</p>
      {book.enhanced && <p>AI wrote the chapter openings and reflection questions.</p>}
      <ol>{book.chapters.map(c => <li key={c.title}>{c.title}</li>)}</ol>
    </header>
    {book.chapters.map((chapter, index) => <ChapterPage key={chapter.title} chapter={chapter} index={index} />)}
  </div>, document.body);
}

type Props = {
  mode: "auto" | "first" | "book" | null;
  results: SavedResult[];
  reflections: string;
  saveReflections: (value: string) => void;
  close: () => void;
};

export default function StoryReader({ mode, results, reflections, saveReflections, close }: Props) {
  const [book, setBook] = useState<Book>();
  const [waiting, setWaiting] = useState(false);
  const [failed, setFailed] = useState(false);
  const open = Boolean(mode);
  useEffect(() => {
    if (!open || book) return;
    const controller = new AbortController();
    planStory(results, controller.signal).then(value => {
      if (controller.signal.aborted) return;
      setWaiting(Boolean(document.querySelector(".run-all-modal, .wire-onboarding-overlay")));
      setBook(restoreReflections(value, reflections));
    }).catch(() => {
      if (!controller.signal.aborted) setFailed(true);
    });
    return () => controller.abort();
  }, [open, results, book, reflections]);

  // Let the existing matching summary finish before presenting a second dialog.
  useEffect(() => {
    if (!waiting || mode !== "auto") return;
    const check = () => {
      if (!document.querySelector(".run-all-modal, .wire-onboarding-overlay")) setWaiting(false);
    };
    const observer = new MutationObserver(check);
    observer.observe(document.body, { childList: true, subtree: true });
    check();
    return () => observer.disconnect();
  }, [waiting, mode]);

  // A sparse import should never interrupt the normal results flow.
  const skip = mode === "auto" && (failed || book?.first.length === 0);
  useEffect(() => { if (skip) close(); }, [skip, close]);
  if (!mode || skip) return null;
  if (mode === "auto" && (!book || waiting)) return <span hidden data-story-pending />;
  return <Reader key={mode} book={book} failed={failed} intro={mode !== "book"}
    close={() => { setFailed(false); close(); }} update={edition => {
      setBook(edition);
      saveReflections(serializeReflections(edition));
    }} />;
}

function Reader({ book, failed, intro, close, update }: {
  book?: Book; failed: boolean; intro: boolean; close: () => void; update: (book: Book) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const pathname = usePathname();
  const router = useRouter();
  const [origin] = useState(pathname);
  const away = pathname !== origin;
  const scroll = useRef(0);
  const rememberPosition = () => { scroll.current = dialog.current?.scrollTop ?? 0; };
  const touch = useRef(0);
  const { hasActiveSubscription } = useAuth();
  const [promo, setPromo] = useState(hasValidPromoAccess);
  const premium = promo || hasActiveSubscription;
  const [first, setFirst] = useState(intro);
  const [page, setPage] = useState(0);
  const [chapter, setChapter] = useState(-1);
  const [name, setName] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [consent, setConsent] = useState(false);
  const [printing, setPrinting] = useState(false);
  useEffect(() => {
    const element = dialog.current!;
    if (away) return;
    element.showModal();
    element.scrollTop = scroll.current;
    const refresh = () => setPromo(hasValidPromoAccess());
    window.addEventListener("premiumAccessUpdated", refresh);
    return () => {
      window.removeEventListener("premiumAccessUpdated", refresh);
      element.close();
    };
  }, [away]);
  useEffect(() => {
    if (away && !pathname.startsWith("/study/")) close();
  }, [away, pathname, close]);
  useEffect(() => {
    if (dialog.current) dialog.current.scrollTop = 0;
  }, [page, chapter, first]);
  useEffect(() => {
    if (!printing) return;
    let active = true;
    const images = Array.from(document.querySelectorAll<HTMLImageElement>(".story-print img"));
    Promise.all(images.map(image => image.decode())).then(() => {
      if (active) window.print();
    }).catch(() => { if (active) setError("The illustrations could not load. Please try again."); })
      .finally(() => { if (active) setPrinting(false); });
    return () => { active = false; };
  }, [printing]);

  async function reflect() {
    if (!book || !consent || !premium || busy) return;
    setBusy(true);
    setError("");
    try {
      const { callLLM } = await import("@/lib/llm-client");
      if (!dialog.current?.open) return;
      const { messages, ...options } = coreCall<{ messages: LLMMessage[]; temperature: number; maxTokens: number }>("story_prompt", book);
      const response = await callLLM(messages, options);
      if (dialog.current?.open) update(coreCall<Book>("story_reflections", { book, response: response.content }));
    } catch {
      setError("We couldn’t add reflections. Your book is unchanged. Check your AI settings or try again.");
    } finally { setBusy(false); }
  }

  const item = book?.first[page];
  const next = () => {
    if (!book) return;
    if (page + 1 < book.first.length) setPage(page + 1);
    else setFirst(false);
  };
  const previous = () => setPage(Math.max(0, page - 1));
  return <>
    {away && pathname.startsWith("/study/") && <aside className="story-return">
      <button onClick={() => router.back()}>← Back to {first ? `discovery ${page + 1}` : book?.chapters[chapter]?.title ?? "My DNA Story"}</button>
      <button aria-label="Dismiss return to story" onClick={close}>×</button>
    </aside>}
    <dialog className="story-reader" ref={dialog} aria-label="My DNA Story" onCancel={event => { if (dialog.current?.querySelector(".modal-overlay")) event.preventDefault(); else close(); }}
    onKeyDown={event => {
      if (!first || !item || event.target instanceof HTMLInputElement) return;
      if (event.key === "ArrowRight") next();
      if (event.key === "ArrowLeft") previous();
    }}>
    <header>
      {chapter >= 0 ? <button onClick={() => setChapter(-1)}>← Contents</button> : <small>MONADIC DNA</small>}
      <SaveToDeviceButton reader />
      <button onClick={close}>{first ? "Skip" : "Close"} ×</button>
    </header>
    <div className="story-body" aria-live="polite">
      {failed ? <p>We couldn’t open your story. Close it and try again.</p>
        : !book ? <p>Gathering your discoveries…</p>
        : !item ? <p>There aren’t enough well-supported matches yet. Try running the full catalog.</p>
        : first ? <div className="story-first" key={page}
          onTouchStart={e => { touch.current = e.touches[0].clientX; }}
          onTouchEnd={e => {
            const dx = e.changedTouches[0].clientX - touch.current;
            if (dx > 65) previous();
            if (dx < -65) next();
          }}>
          <div className="story-art"><Scene name={item.scene} /></div>
          <div>
            <small>DISCOVERY {page + 1} OF {book.first.length}</small>
            <progress value={page + 1} max={book.first.length} />
            <h2>{item.name}</h2>
            <p>{item.fact}</p>
            <p>{item.finding}</p>
            <small>{[item.evidence, item.accession, item.p && "p " + item.p].filter(Boolean).join(" · ")}</small>
            <FavoriteButton id={item.id} />
            <Link href={`/study/${item.id}`} prefetch={false} onClick={rememberPosition}>Explore this match ↗</Link>
            <p className="story-note">One variant can’t predict your health or personality.</p>
            <div className="story-actions">
              {page > 0 && <button onClick={previous}>Back</button>}
              <button className="story-primary" onClick={next}>{page + 1 === book.first.length ? "Open My DNA Story" : "Next discovery →"}</button>
            </div>
          </div>
        </div>
        : chapter >= 0 && (chapter === 0 || premium) ? <>
          <ChapterPage chapter={book.chapters[chapter]} index={chapter} close={rememberPosition} />
          {chapter + 1 < book.chapters.length && (premium
            ? <button className="story-primary" onClick={() => setChapter(chapter + 1)}>Next chapter →</button>
            : <Link href="/subscribe" onClick={close}>Unlock the remaining chapters</Link>)}
        </> : <>
          <div className="story-cover">
            <div><h2>My DNA Story</h2><p>Your illustrated collection of research matches. One association can’t predict your health.</p></div>
            <div className="story-art"><Scene name="library" /></div>
          </div>
          <div className="story-contents">
            {book.chapters.map((c, i) => {
              const label = <><Scene name={c.items[0].scene} /><span>{c.title}</span></>;
              return i && !premium
                ? <Link href="/subscribe" key={c.title} onClick={close}>{label}<small>Premium</small></Link>
                : <button key={c.title} onClick={() => setChapter(i)}>{label} →</button>;
            })}
          </div>
          {!premium ? <p>Read the first chapter free. <Link href="/subscribe" onClick={close}>Premium</Link> includes the full book, optional AI reflections and PDF export.</p>
            : <div className="story-tools">
              <h3>Personalize your book</h3>
              <label><input type="checkbox" checked={consent} disabled={busy} onChange={e => setConsent(e.target.checked)} /> Allow my AI provider to receive chapter themes and selected trait names to write introductions and questions.</label>
              <button disabled={!consent || busy} onClick={reflect}>{busy ? "Writing…" : book.enhanced ? "Refresh AI reflections" : "Add AI reflections"}</button>
              {book.enhanced && <small>AI wrote the chapter openings and questions. Use Save in the main menu to keep them with your encrypted results.</small>}
              <label>Name on the cover (optional) <input maxLength={48} value={name} onChange={e => setName(e.target.value)} /></label>
              <button disabled={printing || busy} className="story-primary" onClick={() => setPrinting(true)}>Print or save as PDF</button>
              <small>The PDF contains your personal findings. Save it somewhere private.</small>
              {error && <p role="alert">{error}</p>}
              {printing && <PrintBook book={book} name={name} />}
            </div>}
        </>}
    </div>
  </dialog></>;
}
