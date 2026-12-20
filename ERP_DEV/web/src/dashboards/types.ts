// Role dashboard previews (2.2-P1, D-437): the view models each dashboard renders, and where the data comes from.
// A preview reads its data through a DashboardSource. Today that is always `sample` (fixed, made-up figures);
// when the role's unit is built, an API-backed source with the same shape replaces it and the screen stays.
// Nothing here is a business rule: no tax, rate or availability is computed on the client.

/** Where a dashboard's data comes from. */
export interface DashboardSource<T> {
  /** "sample" for previews; an API-backed source says "live". */
  readonly kind: "sample" | "live";
  load(): Promise<T>;
}

/** A source that returns fixed sample data and makes no request. */
export function sample<T>(data: T): DashboardSource<T> {
  return { kind: "sample", load: () => Promise.resolve(data) };
}

/** Tones map to the design-system status colours (--ok / --info / --warn / --bad). */
export type Tone = "ok" | "info" | "warn" | "bad" | "neutral";

/** Reception / front desk (2.1-A5; layout from 2.4 §3.9). */
export interface FrontDeskData {
  businessDate: string;
  today: {
    arrivals: { total: number; assigned: number; unassigned: number; ready: number };
    inHouse: number;
    departures: number;
    lateDueOuts: number;
    waiting: number;
    roomsReady: number;
  };
  arrivals: {
    booking: string;
    guest: string;
    roomType: string;
    room?: { number: string; status: "READY" | "CLEANING" | "DIRTY" };
    vip: boolean;
    source: "DIRECT" | "OTA" | "WALK_IN" | "MEMBER";
    sourceName?: string;
    eta: string;
  }[];
  inHouse: { room: string; guest: string; nightsLeft: number; departure: string }[];
  alerts: { kind: "ROOM_READY" | "OVERBOOKED" | "NEEDS_REASSIGNMENT" | "SETTLEMENT_PENDING"; text: string; ref: string }[];
}
