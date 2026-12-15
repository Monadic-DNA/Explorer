"use client";

import { Favorites } from "./Favorites";
import { useResults } from "./ResultsContext";

export default function StoryLinks() {
  const { openStory } = useResults();
  return <><section className="story-invite">
    <div>
      <small>YOUR ILLUSTRATED COLLECTION</small>
      <h2>My DNA Story</h2>
      <p>Follow your matches from everyday habits to the science behind them.</p>
      <div className="story-actions">
        <button onClick={() => openStory("book")}>Open my book</button>
        <button onClick={() => openStory("first")}>Replay my first discoveries →</button>
      </div>
    </div>
    <div className="story-mascot" aria-hidden="true" />
  </section><Favorites /></>;
}
