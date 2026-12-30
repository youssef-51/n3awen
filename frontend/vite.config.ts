/// <reference types="vitest" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import { VitePWA } from 'vite-plugin-pwa';

const gatewayUrl = process.env.VITE_GATEWAY_URL ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['favicon.png', 'apple-touch-icon.png'],
      manifest: {
        name: 'N3awen — Don de nourriture',
        short_name: 'N3awen',
        description: 'Plateforme de don de nourriture en temps réel à Marrakech',
        lang: 'fr',
        id: '/',
        scope: '/',
        orientation: 'portrait',
        categories: ['food', 'lifestyle'],
        theme_color: '#0e7c5b',
        background_color: '#ffffff',
        display: 'standalone',
        start_url: '/',
        // Appui long sur l'icône (Android) : les deux gestes les plus fréquents
        shortcuts: [
          {
            name: 'Poster un don',
            url: '/donations/new',
            icons: [{ src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' }],
          },
          {
            name: 'Carte des dons',
            url: '/donations',
            icons: [{ src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' }],
          },
        ],
        icons: [
          { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png' },
          { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
      workbox: {
        // L'appli elle-même (pages, scripts, styles, polices, images) est gardée sur le téléphone : elle s'ouvre
        // sans réseau. Les données (/api) ne sont jamais mises en cache : une donnée périmée serait pire que rien.
        globPatterns: ['**/*.{js,css,html,woff2,png,svg,ico,webmanifest}'],
        globIgnores: ['**/mockServiceWorker.js'],
        cleanupOutdatedCaches: true,
        // L'API et le WebSocket ne sont jamais mis en cache
        navigateFallbackDenylist: [/^\/api/, /^\/ws/],
        runtimeCaching: [
          {
            // Fond de carte : déjà vu = disponible sans réseau (plan B de la démo)
            urlPattern: /^https:\/\/tile\.openstreetmap\.org\//,
            handler: 'CacheFirst',
            options: {
              cacheName: 'osm-tiles',
              expiration: { maxEntries: 200, maxAgeSeconds: 7 * 24 * 60 * 60 },
              cacheableResponse: { statuses: [0, 200] },
            },
          },
        ],
      },
    }),
  ],
  server: {
    port: 5173,
    // En dev, Vite joue le rôle de Caddy : tout passe par l'api-gateway (make run-gateway, port 8080 ;
    // VITE_GATEWAY_URL=http://localhost:8083 si le 8080 est pris, ou 8083 avec make up-all)
    proxy: {
      '/ws': { target: gatewayUrl.replace(/^http/, 'ws'), ws: true },
      '/api': gatewayUrl,
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: './src/test/setup.ts',
    exclude: ['e2e/**', 'node_modules/**'],
  },
});
