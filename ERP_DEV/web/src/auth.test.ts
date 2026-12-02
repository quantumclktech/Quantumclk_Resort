import { describe, expect, it } from "vitest";
import { loginHint, signInError } from "./auth";

describe("login hint", () => {
  it("takes the email the invite link returns with (2.0 plan §2A step 5)", () => {
    expect(loginHint("?login_hint=ravi.kumar%40example.test")).toBe("ravi.kumar@example.test");
  });
  it("is absent when the page was opened normally", () => {
    expect(loginHint("")).toBeUndefined();
    expect(loginHint("?code=abc&state=xyz")).toBeUndefined();
  });
});

describe("sign-in error", () => {
  it("shows why Auth0 refused the sign-in (e.g. the staff-login rule)", () => {
    expect(signInError("?error=access_denied&error_description=The%20staff%20ERP%20only%20accepts%20staff%20accounts.&state=x"))
      .toBe("The staff ERP only accepts staff accounts.");
  });
  it("has a fallback text and is absent without an error", () => {
    expect(signInError("?error=access_denied")).toBe("Sign-in was refused. Please try again or contact your administrator.");
    expect(signInError("?code=a&state=b")).toBeUndefined();
  });
});
