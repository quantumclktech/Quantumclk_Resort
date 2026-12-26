// Permission checks for the screens (2.2-R4, D-430). UX only: the backend checks every request
// (AUTHENTICATION §5 step 6). The permissions come from /api/v1/me, i.e. from the access token.
import { createContext, useContext, useMemo, type ReactNode } from "react";

const Permissions = createContext<ReadonlySet<string>>(new Set());

export function PermissionsProvider({ permissions, children }: { permissions: readonly string[]; children: ReactNode }) {
  const held = useMemo(() => new Set(permissions), [permissions]);
  return <Permissions.Provider value={held}>{children}</Permissions.Provider>;
}

/** True when the signed-in employee holds the permission (a catalogue code such as "employees.manage"). */
export function usePermission(code: string): boolean {
  return useContext(Permissions).has(code);
}

/** Every permission the signed-in employee holds, e.g. to offer only what they may give (temporary grants, D-454). */
export function useHeldPermissions(): ReadonlySet<string> {
  return useContext(Permissions);
}

/** Renders its children only for a holder of the permission; otherwise the fallback (nothing by default). */
export function Can({ permission, fallback = null, children }: { permission: string; fallback?: ReactNode; children: ReactNode }) {
  return <>{usePermission(permission) ? children : fallback}</>;
}
