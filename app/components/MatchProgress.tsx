"use client";

import { useEffect, useRef } from "react";

export default function MatchProgress({ message, done, close, cancel }: { message: string; done?: boolean; cancel?: () => void; close: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialog = ref.current!;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return <dialog className="story-reader matching" ref={ref} aria-label="Matching your DNA"
    onCancel={event => { event.preventDefault(); if (done) close(); else cancel?.(); }}>
    <div className="home-mascot" />
    <h2>Your discoveries</h2>
    <p role="status">{message}</p>
    {done ? <button className="story-primary" onClick={close}>Close</button> : <progress aria-label="Matching" />}
    {!done && cancel && <button onClick={cancel}>Cancel</button>}
  </dialog>;
}
