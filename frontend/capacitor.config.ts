import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'at.leoway.app',
  appName: 'LeoWay',
  webDir: 'dist/leoway/browser',
  plugins: {
    // The app page runs on https://localhost, the API on https://leoway.lpuehringer.dev. Native HTTP sends the
    // requests from Android instead of the WebView, so the API needs no CORS and the session cookie stays
    // SameSite=Strict for the website (#64).
    CapacitorHttp: { enabled: true },
  },
};

export default config;
