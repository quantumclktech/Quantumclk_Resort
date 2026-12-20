import { defineConfig } from "vitest/config"; // vite config + the `test` section
import { loadEnv } from "vite";
import react from "@vitejs/plugin-react";

// The API is proxied, so ONE public hostname (a tunnel or the VPS) can serve the app and /api/v1 with no CORS.
// Sign-in happens on Auth0's own pages (2.0-I5), so nothing else needs proxying.
const api = { target: "http://localhost:8082", changeOrigin: true, xfwd: true };

export default defineConfig(({ mode }) => {
  // VITE_ALLOWED_HOSTS: extra hostnames the dev server accepts (e.g. the VPS domain), comma-separated.
  const extraHosts = (loadEnv(mode, ".", "VITE_").VITE_ALLOWED_HOSTS ?? "")
    .split(",").map((h) => h.trim()).filter(Boolean);
  return {
    // The ERP is served under /erp/: one public origin is shared with the landing page (at /) and the API (/api),
    // split by path in infra/proxy/Caddyfile (D-124).
    base: "/erp/",
    plugins: [react()],
    server: {
      // 127.0.0.1, not "localhost": on some Node versions "localhost" binds IPv6 [::1] only, and then the proxy
      // (Caddy in Docker, host.docker.internal) and check-stack.ps1 cannot reach the dev server (Q-213).
      host: "127.0.0.1",
      port: 5173,
      strictPort: true, // the Auth0 erp-web app only allows this origin in dev (infra/auth0 @@ERP_WEB_ORIGINS@@)
      allowedHosts: [".ngrok-free.dev", ...extraHosts], // a tunnel/proxy forwards its own Host header
      hmr: { clientPort: 443 }, // HMR through HTTPS: wss://<public host>:443, not :5173
      proxy: { "/api": api },
      // Tests only (vitest runs in mode "test"): App.test.tsx reads the permission catalogue from erp-security, outside
      // this folder, to check every module has a label and icon (2.2-R4 plan §3.4 item 5). The dev server keeps the default.
      ...(mode === "test" ? { fs: { allow: [".", "../services/erp-security/src/main/resources/erp"] } } : {}),
    },
    test: { environment: "jsdom" },
  };
});
