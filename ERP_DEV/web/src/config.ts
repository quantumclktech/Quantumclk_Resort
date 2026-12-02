// Public, non-secret settings (the browser app is public; Auth0 client ids are not secrets, infra/auth0/README.md).

/**
 * Where the API is. Empty/unset = the page's own origin: the ERP (/erp/) and the API (/api) share one origin, split by
 * path by Caddy or the Vite dev proxy (D-124). So the same build works on localhost, the tunnel and the VPS without
 * baking a hostname in. Set the variable only when the API really lives on another host.
 */
export function baseUrl(value: string | undefined, origin = window.location.origin): string {
  const v = value?.trim();
  return (v ? v : origin).replace(/\/+$/, "");
}

export const config = {
  apiUrl: baseUrl(import.meta.env.VITE_API_URL as string | undefined),
  // Auth0 tenant and the erp-web app (2.0-I5). Different per tenant (dev/staging/prod): set in web/.env.
  auth0Domain: (import.meta.env.VITE_AUTH0_DOMAIN as string | undefined) ?? "",
  auth0ClientId: (import.meta.env.VITE_AUTH0_CLIENT_ID as string | undefined) ?? "",
  audience: "erp-api",
  // The resort's official UPI QR image for "Scan QR" payments. Not supplied by the client yet (Q-031).
  upiQrUrl: (import.meta.env.VITE_UPI_QR_URL as string | undefined) ?? "",
};
