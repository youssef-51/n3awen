import { useEffect, useState } from 'react';
import { serverNow } from '../../shared/time/serverClock';

/** Heure du serveur rafraîchie à intervalle régulier (compte à rebours, verrou du code). */
export function useNow(intervalMs = 1000) {
  const [now, setNow] = useState(() => serverNow());
  useEffect(() => {
    const timer = setInterval(() => setNow(serverNow()), intervalMs);
    return () => clearInterval(timer);
  }, [intervalMs]);
  return now;
}
