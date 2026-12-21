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

/** Accounts (2.5-B2; reconciliation dashboard 2.5 §5.9, tiles 2.9 §2.6). Amounts in rupees, display only. */
export type PaymentMethod = "CASH" | "TERMINAL_CARD" | "TERMINAL_UPI" | "GATEWAY" | "MANUAL";
export interface AccountsData {
  businessDate: string;
  paymentsByMethod: { method: PaymentMethod; count: number; amount: number }[];
  exceptions: {
    kind: "UNMATCHED_SETTLEMENT" | "WEBHOOK_NOT_PROCESSED" | "MANUAL_TO_VERIFY" | "DISPUTE";
    ref: string; detail: string; amount: number; age: string;
  }[];
  openShifts: number;
  shifts: { shift: string; cashier: string; expected: number; counted: number; status: "WAITING_APPROVAL" | "APPROVED" }[];
  /** Outstanding receivables by age bucket (2.5 §5.7): 0–30, 31–60, 61–90, 90+ days. */
  ageing: { bucket: "0–30 days" | "31–60 days" | "61–90 days" | "90+ days"; amount: number }[];
  refunds: { ref: string; guest: string; amount: number; reason: string; status: "REQUESTED" | "APPROVED" | "FAILED"; requestedBy: string }[];
}

/** Maintenance technician (2.8-O2/O3; ticket model 2.8 §2.1, "My tickets" phone view §2.2). */
export type TicketPriority = "P1" | "P2" | "P3" | "P4";
export interface MyTicketsData {
  name: string;
  department: string;
  tickets: {
    number: string; priority: TicketPriority; category: string; location: string; summary: string;
    status: "ASSIGNED" | "IN_PROGRESS" | "ON_HOLD"; resolveBy: string; overdue?: boolean; holdReason?: string;
  }[];
}

/** Spa / Facilities (2.8-O8; spa appointment book §4, facility board and check-in §3). */
export interface SpaFacilitiesData {
  businessDate: string;
  therapists: {
    name: string;
    appointments: { time: string; service: string; guest: string; room: string; status: "BOOKED" | "CONFIRMED" | "IN_PROGRESS" | "COMPLETED" | "NO_SHOW" }[];
  }[];
  facilities: {
    name: string; status: "OPEN" | "CLOSED" | "MAINTENANCE"; hours: string;
    checkIns: number; inside: number; capacity: number; note?: string;
  }[];
  /** One sample result of "Verify member" (2.7 verification, 2.8 §3.2). */
  verification: { member: string; number: string; tier: string; status: "ACTIVE" | "EXPIRED"; validTill: string; benefits: { code: string; text: string }[] };
}

/** Owner (2.9-P6; tiles from 2.9 §2.6, KPI definitions §2.3, phone layout D-295). Amounts in rupees, display only. */
export interface OwnerData {
  asOf: string;
  /** The last 14 business dates. Figures are fixed sample values, never worked out on the client. */
  trend: { day: string; occupancy: number; adr: number; revpar: number }[];
  revenue: { category: string; monthToDate: number; lastMonthSameDays: number }[];
  ageing: AccountsData["ageing"];
  members: { active: number; newThisMonth: number; renewalsDue30Days: number };
  /** Share of room nights this month, by source (generic channel names). */
  sourceShare: { source: string; percent: number }[];
}
