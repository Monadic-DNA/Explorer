"use client";

import { useEffect, useRef } from "react";
import Link from "next/link";
import { useResults } from "./ResultsContext";

export function FavoriteButton({ id }: { id: number }) {
  const { favorites, toggleFavorite } = useResults();
  const active = favorites.includes(id);
  return <button className="favorite-action" type="button" aria-pressed={active} onClick={() => toggleFavorite(id)}>
    {active ? "♥ Remove from Favorites" : "♡ Add to Favorites"}
  </button>;
}

export function Favorites() {
  const { favorites, getResult } = useResults();
  const list = useRef<HTMLDetailsElement>(null);
  useEffect(() => {
    const reveal = () => {
      if (location.hash === "#favorites" && list.current) {
        list.current.open = true;
        list.current.scrollIntoView({ block: "center" });
      }
    };
    reveal();
    window.addEventListener("hashchange", reveal);
    return () => window.removeEventListener("hashchange", reveal);
  }, [favorites.length]);
  if (!favorites.length) return null;
  return <details ref={list} id="favorites" className="favorite-list">
    <summary>♥ My Favorites ({favorites.length})</summary>
    <p>Use Save to keep your Favorites with your encrypted results on this device.</p>
    {favorites.map(id => {
      const result = getResult(id);
      return result && <div key={id}>
        <Link prefetch={false} href={`/study/${id}`}>{result.traitName}</Link>
        <FavoriteButton id={id} />
      </div>;
    })}
  </details>;
}
