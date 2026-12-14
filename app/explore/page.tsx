"use client";

import { useState, useMemo, useEffect } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import MenuBar from "../components/MenuBar";
import Footer from "../components/Footer";
import { useResults } from "../components/ResultsContext";
import { useGenotype } from "../components/UserDataUpload";
import { useCustomization } from "../components/CustomizationContext";
import { trackExploreFollowupClicked, trackExplorePageViewed } from "@/lib/analytics";
import {
  buildPreviewInsight,
  formatPreviewEffect,
  getPreviewCategory,
  selectAhaPreviewResults,
} from "@/lib/preview-insights";

const STOP_WORDS = new Set([
  'and', 'or', 'the', 'of', 'with', 'in', 'to', 'a', 'an', 'for', 'by', 'at', 'on',
  'is', 'it', 'its', 'as', 'my', 'our', 'their', 'has', 'have', 'had',
  // Generic medical terms that match too broadly
  'disease', 'disorder', 'syndrome', 'condition', 'related', 'associated',
  'chronic', 'acute', 'primary', 'secondary', 'other', 'type', 'stage',
]);

function extractKeywords(text: string): string[] {
  return text
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, ' ')
    .split(/\s+/)
    .filter(w => w.length > 2 && !STOP_WORDS.has(w));
}

function scoreMatch(keywords: string[], traitName: string): number {
  const trait = traitName.toLowerCase();
  return keywords.reduce((sum, kw) => sum + (trait.includes(kw) ? 1 : 0), 0);
}

export default function ExplorePage() {
  const router = useRouter();
  const { savedResults, loadFromFile } = useResults();
  const { isUploaded } = useGenotype();
  const { customization, status: customizationStatus } = useCustomization();
  const [navigating, setNavigating] = useState(false);
  const [shownIncreased, setShownIncreased] = useState(5);
  const [privateSessionWasCleared, setPrivateSessionWasCleared] = useState(false);
  const [loadResultsError, setLoadResultsError] = useState<string | null>(null);

  useEffect(() => { trackExplorePageViewed(); }, []);
  const [shownDecreased, setShownDecreased] = useState(5);
  const [healthCardPages, setHealthCardPages] = useState<Record<string, number>>({});

  const PAGE_SIZE = 5;
  const hasResults = savedResults.length > 0;
  const isQuickPreview = isUploaded && savedResults.length > 0 && savedResults.length <= 24;

  useEffect(() => {
    if (hasResults) {
      setPrivateSessionWasCleared(false);
      return;
    }

    setPrivateSessionWasCleared(sessionStorage.getItem("monadic_results_session_started") === "true");
  }, [hasResults]);

  const chatQuestion = "I just ran a quick preview on my raw DNA file. Which of these results should I pay attention to first, and what caveats matter?";
  const chatHref = `/dna-chat?q=${encodeURIComponent(chatQuestion)}`;
  const previewInsight = useMemo(
    () => (isQuickPreview ? buildPreviewInsight(savedResults) : null),
    [isQuickPreview, savedResults]
  );

  const stats = useMemo(() => {
    if (!hasResults) return null;
    const increased = savedResults.filter(r => r.riskLevel === "increased").length;
    const decreased = savedResults.filter(r => r.riskLevel === "decreased").length;
    const neutral = savedResults.filter(r => r.riskLevel === "neutral").length;

    // Sort by absolute log(OR) — effect magnitude on a symmetric scale.
    // Requires OR > 1.15 or < 0.87 to filter out near-neutral results.
    const isValidOR = (r: typeof savedResults[0]) =>
      r.effectType === "OR" && r.riskScore > 0.05 && r.riskScore < 50;

    const seen = new Set<number>();
    const unique = savedResults.filter(r => {
      if (seen.has(r.studyId)) return false;
      seen.add(r.studyId);
      return true;
    });

    const topIncreased = unique
      .filter(r => r.riskLevel === "increased" && isValidOR(r) && r.riskScore >= 1.15)
      .sort((a, b) => Math.log(b.riskScore) - Math.log(a.riskScore));

    const topDecreased = unique
      .filter(r => r.riskLevel === "decreased" && isValidOR(r) && r.riskScore <= 0.87)
      .sort((a, b) => Math.log(a.riskScore) - Math.log(b.riskScore));

    return { increased, decreased, neutral, topIncreased, topDecreased, unique };
  }, [savedResults, hasResults]);

  const previewStarterResults = useMemo(() => {
    if (!isQuickPreview) return [];

    return selectAhaPreviewResults(savedResults, 4);
  }, [isQuickPreview, savedResults]);

  const healthMatches = useMemo(() => {
    if (!hasResults || !customization || !stats) return [];
    const conditions = [
      ...(customization.personalConditions ?? []).map(c => ({ label: c, type: 'personal' as const })),
      ...(customization.familyConditions ?? []).map(c => ({ label: c, type: 'family' as const })),
    ];
    if (conditions.length === 0) return [];

    return conditions
      .map(({ label, type }) => {
        const keywords = extractKeywords(label);
        if (keywords.length === 0) return null;
        const matches = stats.unique
          .map(r => ({ result: r, score: scoreMatch(keywords, r.traitName) }))
          .filter(({ score }) => score > 0)
          .sort((a, b) => b.score - a.score)
          .slice(0, 20)
          .map(({ result }) => result);
        if (matches.length === 0) return null;
        return { label, type, matches };
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);
  }, [hasResults, customization, stats]);

  const handleRandom = () => {
    if (!hasResults) return;
    setNavigating(true);
    const result = savedResults[Math.floor(Math.random() * savedResults.length)];
    router.push(`/study/${result.studyId}`);
  };

  const handleRunFullAnalysis = () => {
    trackExploreFollowupClicked("run_full_analysis");
    window.dispatchEvent(new CustomEvent("startRunAllAnalysis"));
  };

  const handleOpenPersonalization = () => {
    trackExploreFollowupClicked("personalize");
    window.dispatchEvent(new CustomEvent("openPersonalization"));
  };

  const handleLoadSavedResults = async () => {
    setLoadResultsError(null);
    try {
      await loadFromFile();
    } catch (error) {
      setLoadResultsError(error instanceof Error ? error.message : "Could not load the results file.");
    }
  };

  return (
    <div className="app-container">
      <MenuBar />
      <main className="page">

        {/* Page header */}
        <div className="explore-page-header">
          <h1 className="explore-page-title">Explore Your DNA</h1>
          <p className="explore-page-subtitle">
            Discover what your genome says about thousands of traits and conditions — all privately, in your browser.
          </p>
        </div>

        {hasResults ? (
          <>
            {/* Stats bar */}
            <div className="explore-stats-bar">
              <div className="explore-stat">
                <span className="explore-stat-value">{savedResults.length.toLocaleString()}</span>
                <span className="explore-stat-label">results analyzed</span>
              </div>
              <div className="explore-stat-divider" />
              <div className="explore-stat">
                <span className="explore-stat-value explore-stat-value--increased">{stats!.increased}</span>
                <span className="explore-stat-label">elevated risk</span>
              </div>
              <div className="explore-stat-divider" />
              <div className="explore-stat">
                <span className="explore-stat-value explore-stat-value--decreased">{stats!.decreased}</span>
                <span className="explore-stat-label">reduced risk</span>
              </div>
              <div className="explore-stat-divider" />
              <div className="explore-stat">
                <span className="explore-stat-value">{stats!.neutral}</span>
                <span className="explore-stat-label">neutral</span>
              </div>
            </div>

            {isQuickPreview && previewInsight && (
              <section className="explore-next-steps" aria-label="Quick preview next steps">
                <div className="explore-next-steps-copy">
                  <span className="explore-next-steps-eyebrow">First readout</span>
                  <h2>{previewInsight.headline}</h2>
                  <p>
                    The quick preview scanned a wider candidate set and kept {savedResults.length.toLocaleString()} readable matches. This starter set has {previewInsight.elevatedCount} elevated and {previewInsight.protectiveCount} reduced associations. Treat these as research leads, not diagnoses.
                  </p>
                </div>

                <div className="explore-next-actions">
                  <button className="explore-next-primary" onClick={handleRunFullAnalysis}>
                    Run the full catalog
                  </button>
                  <Link
                    className="explore-next-secondary"
                    href={chatHref}
                    onClick={() => trackExploreFollowupClicked("ask_dna_chat")}
                  >
                    Ask what matters first
                  </Link>
                  <button className="explore-next-secondary" onClick={handleOpenPersonalization}>
                    Add health history
                  </button>
                  <Link
                    className="explore-next-secondary"
                    href="/browse"
                    onClick={() => trackExploreFollowupClicked("browse")}
                  >
                    Browse all studies
                  </Link>
                </div>

                <div className="explore-preview-guide">
                  {previewInsight.standout && (
                    <Link
                      href={`/study/${previewInsight.standout.studyId}`}
                      className="explore-preview-insight-card explore-preview-insight-card--link"
                    >
                      <strong>Standout match</strong>
                      <span className="explore-preview-insight-title">{previewInsight.standout.traitName}</span>
                      <small>{getPreviewCategory(previewInsight.standout).label}, {formatPreviewEffect(previewInsight.standout)}</small>
                    </Link>
                  )}
                  <div className="explore-preview-insight-card">
                    <strong>Main themes</strong>
                    <div className="explore-theme-list" aria-label="Main quick preview themes">
                      {previewInsight.themes.map((theme) => (
                        <span key={theme.label}>{theme.label} <b>{theme.count}</b></span>
                      ))}
                    </div>
                  </div>
                  <Link
                    href={chatHref}
                    className="explore-preview-insight-card explore-preview-insight-card--link"
                    onClick={() => trackExploreFollowupClicked("preview_best_question")}
                  >
                    <strong>Best next question</strong>
                    <span>Which of these findings should I read first, and what caveats matter?</span>
                  </Link>
                </div>

                {previewStarterResults.length > 0 && (
                  <div className="explore-preview-results-panel">
                    <h3>Start with these preview matches</h3>
                    <div className="explore-preview-result-list">
                      {previewStarterResults.map((result) => (
                        <Link
                          key={`${result.studyId}-${result.matchedSnp}-${result.traitName}`}
                          href={`/study/${result.studyId}`}
                          className={`explore-highlight-item explore-highlight-item--${result.riskLevel}`}
                        >
                          <span className="explore-highlight-trait" title={result.traitName}>{result.traitName}</span>
                          <span className="explore-highlight-score">
                            {formatPreviewEffect(result, true)}
                          </span>
                        </Link>
                      ))}
                    </div>
                  </div>
                )}
              </section>
            )}

            {/* Discovery card */}
            <div className="explore-discovery-card">
              <div className="explore-discovery-content">
                <div className="explore-discovery-icon">🎲</div>
                <div>
                  <h2 className="explore-discovery-title">Discover a random result</h2>
                  <p className="explore-discovery-body">
                    Jump to a study from your analyzed results. Each click surfaces a different genetic association — a great way to stumble on something surprising.
                  </p>
                </div>
              </div>
              <button
                className="explore-discovery-button"
                onClick={handleRandom}
                disabled={navigating}
              >
                {navigating ? "Loading..." : "Take me somewhere →"}
              </button>
            </div>

            {/* Highlights */}
            {(stats!.topIncreased.length > 0 || stats!.topDecreased.length > 0) && (
              <div className="explore-highlights">
                {stats!.topIncreased.length > 0 && (
                  <div className="explore-highlight-group">
                    <h3 className="explore-highlight-heading">Largest elevated effect sizes in your results</h3>
                    <div className="explore-highlight-list">
                      {stats!.topIncreased.slice(0, shownIncreased).map(r => (
                        <Link key={r.studyId} href={`/study/${r.studyId}`} className="explore-highlight-item explore-highlight-item--increased">
                          <span className="explore-highlight-trait" title={r.traitName}>{r.traitName}</span>
                          <span className="explore-highlight-score">{r.riskScore.toFixed(2)}x ↑</span>
                        </Link>
                      ))}
                    </div>
                    {shownIncreased < stats!.topIncreased.length && (
                      <button className="explore-show-more" onClick={() => setShownIncreased(n => n + PAGE_SIZE)}>
                        Show {Math.min(PAGE_SIZE, stats!.topIncreased.length - shownIncreased)} more
                      </button>
                    )}
                  </div>
                )}
                {stats!.topDecreased.length > 0 && (
                  <div className="explore-highlight-group">
                    <h3 className="explore-highlight-heading">Largest protective effect sizes in your results</h3>
                    <div className="explore-highlight-list">
                      {stats!.topDecreased.slice(0, shownDecreased).map(r => (
                        <Link key={r.studyId} href={`/study/${r.studyId}`} className="explore-highlight-item explore-highlight-item--decreased">
                          <span className="explore-highlight-trait" title={r.traitName}>{r.traitName}</span>
                          <span className="explore-highlight-score">{r.riskScore.toFixed(2)}x ↓</span>
                        </Link>
                      ))}
                    </div>
                    {shownDecreased < stats!.topDecreased.length && (
                      <button className="explore-show-more" onClick={() => setShownDecreased(n => n + PAGE_SIZE)}>
                        Show {Math.min(PAGE_SIZE, stats!.topDecreased.length - shownDecreased)} more
                      </button>
                    )}
                  </div>
                )}
              </div>
            )}

            {/* Personalization notice */}
            {customizationStatus === 'not-set' && (
              <div className="explore-personalization-notice">
                <span className="explore-personalization-notice-icon">🧬</span>
                <div>
                  <strong>Add your health history for personalized results.</strong>{' '}
                  The "Based on your health history" section matches your genetic results to conditions you or your family have. Click <strong>Personalize</strong> in the menu above to set it up.
                </div>
              </div>
            )}
            {customizationStatus === 'locked' && (
              <div className="explore-personalization-notice">
                <span className="explore-personalization-notice-icon">🔒</span>
                <div>
                  <strong>Unlock personalization to see condition-matched results.</strong>{' '}
                  Your health history is saved but locked. Click <strong>Personalize</strong> in the menu above and enter your password to unlock it.
                </div>
              </div>
            )}
            {customizationStatus === 'unlocked' && healthMatches.length === 0 &&
              (customization?.personalConditions?.length ?? 0) === 0 &&
              (customization?.familyConditions?.length ?? 0) === 0 && (
              <div className="explore-personalization-notice">
                <span className="explore-personalization-notice-icon">🧬</span>
                <div>
                  <strong>No health conditions added yet.</strong>{' '}
                  Add personal and family conditions in <strong>Personalize</strong> to see traits matched to your health history.
                </div>
              </div>
            )}

            {/* Health history matches */}
            {healthMatches.length > 0 && (
              <div className="explore-health-section">
                <h2 className="explore-section-title">Based on your health history</h2>
                <div className="explore-health-grid">
                  {healthMatches.map(({ label, type, matches }) => {
                    const page = healthCardPages[label] ?? 0;
                    const pageSize = 5;
                    const pageMatches = matches.slice(page * pageSize, (page + 1) * pageSize);
                    const hasPrev = page > 0;
                    const hasNext = (page + 1) * pageSize < matches.length;
                    return (
                      <div key={label} className="explore-health-card">
                        <div className="explore-health-card-header">
                          <span className="explore-health-condition">{label}</span>
                          <span className={`explore-health-tag explore-health-tag--${type}`}>
                            {type === 'personal' ? 'Your history' : 'Family history'}
                          </span>
                        </div>
                        <div className="explore-highlight-list">
                          {pageMatches.map(r => (
                            <Link
                              key={r.studyId}
                              href={`/study/${r.studyId}`}
                              className={`explore-highlight-item explore-highlight-item--${r.riskLevel}`}
                            >
                              <span className="explore-highlight-trait" title={r.traitName}>{r.traitName}</span>
                              <span className="explore-highlight-score">
                                {r.riskLevel === 'increased' ? `${r.riskScore.toFixed(2)}x ↑`
                                  : r.riskLevel === 'decreased' ? `${r.riskScore.toFixed(2)}x ↓`
                                  : '→'}
                              </span>
                            </Link>
                          ))}
                        </div>
                        {(hasPrev || hasNext) && (
                          <div className="explore-health-card-nav">
                            <button
                              className="explore-health-card-nav-btn"
                              onClick={() => setHealthCardPages(p => ({ ...p, [label]: page - 1 }))}
                              disabled={!hasPrev}
                              aria-label="Previous"
                            >
                              ←
                            </button>
                            <span className="explore-health-card-nav-count">
                              {page * pageSize + 1}–{Math.min((page + 1) * pageSize, matches.length)} of {matches.length}
                            </span>
                            <button
                              className="explore-health-card-nav-btn"
                              onClick={() => setHealthCardPages(p => ({ ...p, [label]: page + 1 }))}
                              disabled={!hasNext}
                              aria-label="Next"
                            >
                              →
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            {/* Browse CTA */}
            <div className="explore-browse-cta">
              <p>Want to search by trait, filter by significance, or run new analyses?</p>
              <Link href="/browse" className="explore-browse-link">Go to Browse →</Link>
            </div>
          </>
        ) : (
          <>
            {privateSessionWasCleared && (
              <section className="explore-session-recovery" aria-label="Private session recovery">
                <div>
                  <span className="explore-next-steps-eyebrow">Private session cleared</span>
                  <h2>Your previous results were kept in memory and cleared by the page reload.</h2>
                  <p>
                    This protects your DNA data from being stored automatically. Reload a saved results file, or go back to the home page and run the quick preview again. Next time, use the Save button to keep an encrypted copy on this device.
                  </p>
                  {loadResultsError && <p className="explore-session-recovery-error">{loadResultsError}</p>}
                </div>
                <div className="explore-session-recovery-actions">
                  <button className="explore-next-primary" onClick={handleLoadSavedResults}>
                    Load saved results
                  </button>
                  <Link className="explore-next-secondary" href="/">
                    Upload again
                  </Link>
                </div>
              </section>
            )}

            {/* Empty state — how it works */}
            <div className="explore-how-it-works">
              <h2 className="explore-section-title">How it works</h2>
              <div className="explore-steps">
                <div className={`explore-step ${isUploaded ? "explore-step--done" : "explore-step--active"}`}>
                  <div className="explore-step-number">{isUploaded ? "✓" : "1"}</div>
                  <div className="explore-step-content">
                    <h3>Load your DNA data</h3>
                    <p>
                      Upload your raw DNA file from 23andMe, AncestryDNA, or another provider using the <strong>My Data</strong> button at the top of the page. Your data never leaves your device.
                    </p>
                    {!isUploaded && (
                      <p className="explore-step-note">
                        Need to download your raw data?{" "}
                        <a href="https://monadicdna.com/guide/23andme" target="_blank" rel="noopener noreferrer">23andMe guide</a>
                        {" · "}
                        <a href="https://monadicdna.com/guide/ancestry" target="_blank" rel="noopener noreferrer">AncestryDNA guide</a>
                      </p>
                    )}
                  </div>
                </div>

                <div className="explore-step explore-step--waiting">
                  <div className="explore-step-number">2</div>
                  <div className="explore-step-content">
                    <h3>Run All in Browse</h3>
                    <p>
                      Head to <Link href="/browse">Browse</Link> and click <strong>Run All</strong>. The app will match your DNA against thousands of GWAS studies — finding every genetic association in the catalog that overlaps with your variants.
                    </p>
                    <p className="explore-step-note">This takes about 30–60 seconds depending on your device.</p>
                  </div>
                </div>

                <div className="explore-step explore-step--waiting">
                  <div className="explore-step-number">3</div>
                  <div className="explore-step-content">
                    <h3>Explore your results</h3>
                    <p>
                      Come back here to browse your personal results, discover random associations, and get AI-powered interpretations of what each finding means for you specifically.
                    </p>
                  </div>
                </div>
              </div>
            </div>

            {/* What you'll discover */}
            <div className="explore-preview-cards">
              <h2 className="explore-section-title">What you'll discover</h2>
              <div className="explore-preview-grid">
                <div className="explore-preview-card">
                  <span className="explore-preview-icon">🧬</span>
                  <h3>Trait associations</h3>
                  <p>See which genetic variants you carry and what traits they're linked to — from height and cholesterol to sleep patterns and immune response.</p>
                </div>
                <div className="explore-preview-card">
                  <span className="explore-preview-icon">🔬</span>
                  <h3>Study-level detail</h3>
                  <p>Each result links to the full published study — with sample sizes, p-values, effect sizes, and links to PubMed and the GWAS Catalog.</p>
                </div>
                <div className="explore-preview-card">
                  <span className="explore-preview-icon">🤖</span>
                  <h3>Private AI interpretation</h3>
                  <p>Get a plain-language explanation of what each result means for your biology, with follow-up suggestions tailored to your background.</p>
                </div>
              </div>
            </div>

            {/* CTA */}
            <div className="explore-empty-cta">
              <Link href="/browse" className="primary-button">
                Go to Browse and Run All →
              </Link>
            </div>
          </>
        )}
      </main>
      <Footer />
    </div>
  );
}
