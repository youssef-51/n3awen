import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { BrowserRouter } from 'react-router-dom';
import 'leaflet/dist/leaflet.css';
import './index.css';
import './shared/i18n/i18n';
import App from './app/App';
import { restoreSession } from './shared/auth/session';

const queryClient = new QueryClient({
  defaultOptions: { queries: { staleTime: 30_000, retry: 1 } },
});

async function start() {
  // npm run dev:mock : toutes les requêtes /api sont simulées par MSW (voir src/mocks/handlers.ts)
  if (import.meta.env.MODE === 'mock') {
    const { worker } = await import('./mocks/browser');
    await worker.start({ onUnhandledRequest: 'bypass' });
  }

  // Rechargement de page ou retour sur la PWA : le cookie de refresh token rétablit la session avant le premier affichage,
  // pour que les écrans protégés ne renvoient pas vers /login.
  await restoreSession();

  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      <QueryClientProvider client={queryClient}>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </QueryClientProvider>
    </StrictMode>,
  );
}

void start();
