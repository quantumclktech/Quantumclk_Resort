import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { Can, PermissionsProvider, usePermission } from "./permissions";

afterEach(cleanup);

function Shows({ code }: { code: string }) {
  return <p>{usePermission(code) ? "yes" : "no"}</p>;
}

describe("usePermission / <Can> (2.2-R4, D-430)", () => {
  it("answers from the permissions it was given", () => {
    render(<PermissionsProvider permissions={["employees.read"]}><Shows code="employees.read" /><Shows code="employees.manage" /></PermissionsProvider>);
    expect(screen.getAllByRole("paragraph").map((p) => p.textContent)).toEqual(["yes", "no"]);
  });

  it("is false outside a provider (nothing is shown by default)", () => {
    render(<Shows code="employees.read" />);
    expect(screen.getByText("no")).toBeTruthy();
  });

  it("<Can> shows its children only with the permission, else the fallback", () => {
    render(
      <PermissionsProvider permissions={["memberships.register"]}>
        <Can permission="memberships.register"><span>register</span></Can>
        <Can permission="employees.manage" fallback={<span>no manage</span>}><span>manage</span></Can>
      </PermissionsProvider>,
    );
    expect(screen.getByText("register")).toBeTruthy();
    expect(screen.queryByText("manage")).toBeNull();
    expect(screen.getByText("no manage")).toBeTruthy();
  });
});
