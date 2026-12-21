// The role previews (2.2-P1, D-437): one entry per role that has no screens yet. A preview is not a role, not a
// permission and not a catalogue module; it is a design sample shown to holders of roles.assign while the flag is on.
// When a role's unit is built, its entry leaves this list and its real module appears through /me (ADR-007).
import type { ComponentType } from "react";
import { FRONT_DESK, HOUSEKEEPING, MY_TASKS, RESERVATIONS } from "./sample";
import { HousekeeperPreview } from "./HousekeeperPreview";
import { HousekeepingPreview } from "./HousekeepingPreview";
import { ReceptionPreview } from "./ReceptionPreview";
import { ReservationsPreview } from "./ReservationsPreview";
import { sample, type DashboardSource } from "./types";

export interface RolePreview<T = never> {
  /** URL part: #previews/<slug>. */
  slug: string;
  /** The role code the Decision Pack / ADR-007 plans. */
  role: string;
  title: string;
  /** The work unit that builds the role and its real screens. */
  unit: string;
  /** The plan section the layout follows. */
  source: string;
  summary: string;
  data: DashboardSource<T>;
  View: ComponentType<{ data: T }>;
}

// Each entry is typed by its own data; the list only needs the shared fields.
function entry<T>(p: RolePreview<T>): RolePreview<unknown> {
  return p as unknown as RolePreview<unknown>;
}

export const ROLE_PREVIEWS: readonly RolePreview<unknown>[] = [
  entry({
    slug: "reception", role: "RECEPTION", title: "Reception", unit: "2.1-A5", source: "2.4 plan §3.9",
    summary: "Today's arrivals, in-house guests, alerts and quick actions.",
    data: sample(FRONT_DESK), View: ReceptionPreview,
  }),
  entry({
    slug: "reservations-manager", role: "RESERVATIONS_MANAGER", title: "Reservations Manager", unit: "2.1-A3",
    source: "2.1 plan B5, ADR-007 §3",
    summary: "Occupancy for the next 14 days, rate changes for the GM, OTA channel health, pickup by source.",
    data: sample(RESERVATIONS), View: ReservationsPreview,
  }),
  entry({
    slug: "housekeeping-supervisor", role: "HOUSEKEEPING_SUPERVISOR", title: "Housekeeping Supervisor", unit: "2.3-M5",
    source: "2.4 plan §4.3",
    summary: "Tasks by status and zone, inspections, urgent rooms, staff load, lost and found.",
    data: sample(HOUSEKEEPING), View: HousekeepingPreview,
  }),
  entry({
    slug: "housekeeper", role: "HOUSEKEEPER", title: "Housekeeper", unit: "2.3-M5", source: "2.4 plan §4.3 (phone)",
    summary: "My tasks on the phone, most urgent first, with Start, Finish and Report issue.",
    data: sample(MY_TASKS), View: HousekeeperPreview,
  }),
];

/** On in development unless VITE_ROLE_PREVIEWS=false; in a build only when VITE_ROLE_PREVIEWS=true. */
export function previewsEnabled(): boolean {
  const flag = import.meta.env.VITE_ROLE_PREVIEWS;
  if (flag === "true") return true;
  if (flag === "false") return false;
  return Boolean(import.meta.env.DEV);
}
