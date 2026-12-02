// The page's Content Security Policy must let the Auth0 SDK work (2.0-I5 live test: a CSP still written for Keycloak
// blocked the token exchange and the SDK's refresh-token worker, leaving a blank page after sign-in).
import html from "../index.html?raw";
import { describe, expect, it } from "vitest";

const csp = /Content-Security-Policy"\s+content="([^"]+)"/.exec(html)?.[1] ?? "";
const directive = (name: string) => csp.split(";").map((d) => d.trim()).find((d) => d.startsWith(name + " ")) ?? "";

describe("Content Security Policy", () => {
  it("allows the Auth0 tenant for the token exchange and the silent session check", () => {
    expect(directive("connect-src")).toContain("https://%VITE_AUTH0_DOMAIN%");
    expect(directive("frame-src")).toContain("https://%VITE_AUTH0_DOMAIN%");
  });
  it("allows the SDK's refresh-token worker", () => {
    expect(directive("worker-src")).toContain("blob:");
  });
  it("has no Keycloak left", () => {
    expect(csp).not.toContain("8081");
  });
});
