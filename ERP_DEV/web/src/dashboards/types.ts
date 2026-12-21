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

/** Reservations Manager (2.1-A3; dashboard content from 2.1-B5 and ADR-007 §3). */
export interface ReservationsData {
  /** One entry per day, the next 14 days: rooms sold out of rooms available. */
  occupancy: { day: string; sold: number; available: number }[];
  ratePlans: { plan: string; roomType: string; current: number; proposed: number; from: string; requestedBy: string }[];
  channels: { channel: string; status: "HEALTHY" | "FAILED" | "NEEDS_REVIEW"; lastPush: string; failedJobs: number; needsReview: number }[];
  /** Bookings made in the last 7 days, by source. */
  pickup: { source: string; bookings: number }[];
}

export type HkTaskType =
  | "CHECKOUT_CLEAN" | "DAILY_SERVICE" | "TOUCH_UP" | "DEEP_CLEAN" | "AFTER_BLOCK_CLEAN" | "INSPECTION" | "WELCOME_AMENITY";
export type HkPriority = "URGENT" | "HIGH" | "NORMAL";
export type HkZone = "MAIN_BUILDING" | "COTTAGE_ZONE";

/** Housekeeping Supervisor (2.3-M5; HK dashboard from 2.4 §4.3, task fields from §4.1). */
export interface HousekeepingData {
  counts: { open: number; assigned: number; inProgress: number; done: number; waitingInspection: number };
  byZone: { zone: HkZone; open: number; assigned: number; inProgress: number; done: number }[];
  inspections: { room: string; type: HkTaskType; cleanedBy: string; finished: string }[];
  urgent: { room: string; reason: string }[];
  staffLoad: { name: string; zone: HkZone; tasks: number }[];
  lostFound: { item: string; foundIn: string; foundBy: string; status: "FOUND" | "STORED" | "RETURNED" }[];
}

/** Housekeeper (2.3-M5; "My tasks (phone)" from 2.4 §4.3). */
export interface MyTasksData {
  name: string;
  tasks: {
    id: string; room: string; zone: HkZone; type: HkTaskType; priority: HkPriority;
    status: "ASSIGNED" | "IN_PROGRESS"; note?: string; checklist?: { done: number; total: number };
  }[];
}
