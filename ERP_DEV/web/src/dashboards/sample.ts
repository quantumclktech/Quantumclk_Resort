// Sample data for the role previews (2.2-P1, D-437). Made up: no real guest, booking, rate or tax. Names are invented,
// channels are generic ("OTA A"), and every figure is a fixed number, never computed from a rule.
import type {
  AccountsData, FrontDeskData, HousekeepingData, MyTasksData, MyTicketsData, OwnerData, ReservationsData,
  SpaFacilitiesData,
} from "./types";

export const FRONT_DESK: FrontDeskData = {
  businessDate: "Monday, 21 December (sample day)",
  today: {
    arrivals: { total: 12, assigned: 9, unassigned: 3, ready: 6 },
    inHouse: 31,
    departures: 8,
    lateDueOuts: 2,
    waiting: 1,
    roomsReady: 14,
  },
  arrivals: [
    { booking: "GH-S1041", guest: "Meera Kulkarni", roomType: "Wooden Cottage", room: { number: "C4", status: "READY" }, vip: true, source: "DIRECT", eta: "11:30" },
    { booking: "GH-S1042", guest: "Arjun Nair", roomType: "Premium Queen", room: { number: "104", status: "CLEANING" }, vip: false, source: "OTA", sourceName: "OTA A", eta: "13:00" },
    { booking: "GH-S1043", guest: "Farah Siddiqui", roomType: "Suite", room: { number: "201", status: "READY" }, vip: false, source: "MEMBER", eta: "14:00" },
    { booking: "GH-S1044", guest: "Vikram Hegde", roomType: "Private Pool Cottage", vip: true, source: "DIRECT", eta: "15:30" },
    { booking: "GH-S1045", guest: "Lakshmi Iyer", roomType: "Premium Twin", room: { number: "112", status: "DIRTY" }, vip: false, source: "OTA", sourceName: "OTA B", eta: "16:00" },
    { booking: "GH-S1046", guest: "Rahul Deshpande", roomType: "Premium Queen", vip: false, source: "WALK_IN", eta: "—" },
  ],
  inHouse: [
    { room: "C2", guest: "Ananya Rao", nightsLeft: 2, departure: "23 Dec" },
    { room: "106", guest: "Sandeep Joshi", nightsLeft: 0, departure: "Today" },
    { room: "203", guest: "Priya Menon", nightsLeft: 1, departure: "22 Dec" },
    { room: "P1", guest: "Kiran Patil", nightsLeft: 3, departure: "24 Dec" },
    { room: "110", guest: "Neha Gupta", nightsLeft: 0, departure: "Today" },
  ],
  alerts: [
    { kind: "ROOM_READY", text: "Room 201 is ready for Farah Siddiqui", ref: "GH-S1043" },
    { kind: "NEEDS_REASSIGNMENT", text: "Room 112 still dirty, arrival due 16:00", ref: "GH-S1045" },
    { kind: "SETTLEMENT_PENDING", text: "Room 106 checking out with ₹4,850 to settle", ref: "106" },
    { kind: "OVERBOOKED", text: "Premium Queen over by 1 on 24 Dec", ref: "Premium Queen" },
  ],
};

const DAYS = ["Mon 21", "Tue 22", "Wed 23", "Thu 24", "Fri 25", "Sat 26", "Sun 27",
  "Mon 28", "Tue 29", "Wed 30", "Thu 31", "Fri 1", "Sat 2", "Sun 3"];
const SOLD = [31, 34, 38, 44, 46, 46, 41, 36, 39, 45, 46, 46, 40, 28];

export const RESERVATIONS: ReservationsData = {
  occupancy: DAYS.map((day, i) => ({ day, sold: SOLD[i], available: 46 })),
  ratePlans: [
    { plan: "New Year Escape", roomType: "Wooden Cottage", current: 9500, proposed: 12500, from: "29 Dec", requestedBy: "Rohini Shetty" },
    { plan: "Bed & Breakfast", roomType: "Premium Queen", current: 6200, proposed: 6800, from: "1 Jan", requestedBy: "Rohini Shetty" },
    { plan: "Members Weekend", roomType: "Suite", current: 11000, proposed: 10500, from: "9 Jan", requestedBy: "Imran Khan" },
  ],
  channels: [
    { channel: "OTA A", status: "HEALTHY", lastPush: "2 min ago", failedJobs: 0, needsReview: 0 },
    { channel: "OTA B", status: "FAILED", lastPush: "48 min ago", failedJobs: 3, needsReview: 0 },
    { channel: "OTA C", status: "NEEDS_REVIEW", lastPush: "6 min ago", failedJobs: 0, needsReview: 2 },
  ],
  pickup: [
    { source: "Direct (website)", bookings: 18 },
    { source: "OTA A", bookings: 14 },
    { source: "OTA B", bookings: 9 },
    { source: "Members", bookings: 6 },
    { source: "Walk-in", bookings: 3 },
  ],
};

export const HOUSEKEEPING: HousekeepingData = {
  counts: { open: 4, assigned: 9, inProgress: 5, done: 14, waitingInspection: 3 },
  byZone: [
    { zone: "MAIN_BUILDING", open: 3, assigned: 6, inProgress: 3, done: 9 },
    { zone: "COTTAGE_ZONE", open: 1, assigned: 3, inProgress: 2, done: 5 },
  ],
  inspections: [
    { room: "201", type: "CHECKOUT_CLEAN", cleanedBy: "Savita Naik", finished: "10:42" },
    { room: "C4", type: "CHECKOUT_CLEAN", cleanedBy: "Manjunath Gowda", finished: "11:05" },
    { room: "108", type: "DEEP_CLEAN", cleanedBy: "Rekha Pawar", finished: "11:20" },
  ],
  urgent: [
    { room: "104", reason: "Guest waiting in the lobby since 12:40" },
    { room: "112", reason: "VIP arrival at 16:00, room still dirty" },
  ],
  staffLoad: [
    { name: "Savita Naik", zone: "MAIN_BUILDING", tasks: 5 },
    { name: "Rekha Pawar", zone: "MAIN_BUILDING", tasks: 4 },
    { name: "Manjunath Gowda", zone: "COTTAGE_ZONE", tasks: 3 },
    { name: "Suresh Bhat", zone: "COTTAGE_ZONE", tasks: 2 },
  ],
  lostFound: [
    { item: "Black wristwatch", foundIn: "Room 106", foundBy: "Savita Naik", status: "STORED" },
    { item: "Child's sandals", foundIn: "Pool deck", foundBy: "Suresh Bhat", status: "FOUND" },
    { item: "Phone charger", foundIn: "Room C2", foundBy: "Manjunath Gowda", status: "RETURNED" },
  ],
};

export const MY_TASKS: MyTasksData = {
  name: "Savita Naik",
  tasks: [
    { id: "T-311", room: "104", zone: "MAIN_BUILDING", type: "CHECKOUT_CLEAN", priority: "URGENT", status: "ASSIGNED",
      note: "Guest waiting in the lobby since 12:40" },
    { id: "T-314", room: "112", zone: "MAIN_BUILDING", type: "CHECKOUT_CLEAN", priority: "HIGH", status: "IN_PROGRESS",
      note: "VIP arrival 16:00", checklist: { done: 4, total: 9 } },
    { id: "T-302", room: "203", zone: "MAIN_BUILDING", type: "DAILY_SERVICE", priority: "NORMAL", status: "ASSIGNED" },
    { id: "T-305", room: "205", zone: "MAIN_BUILDING", type: "TOUCH_UP", priority: "NORMAL", status: "ASSIGNED" },
    { id: "T-309", room: "110", zone: "MAIN_BUILDING", type: "WELCOME_AMENITY", priority: "NORMAL", status: "ASSIGNED" },
  ],
};

export const ACCOUNTS: AccountsData = {
  businessDate: "Monday, 21 December (sample day)",
  paymentsByMethod: [
    { method: "TERMINAL_CARD", count: 14, amount: 186400 },
    { method: "TERMINAL_UPI", count: 22, amount: 142750 },
    { method: "GATEWAY", count: 9, amount: 96300 },
    { method: "CASH", count: 7, amount: 28600 },
    { method: "MANUAL", count: 2, amount: 15200 },
  ],
  exceptions: [
    { kind: "UNMATCHED_SETTLEMENT", ref: "PAY-88412", detail: "Terminal sale not in the settlement file", amount: 12400, age: "1 day" },
    { kind: "MANUAL_TO_VERIFY", ref: "PAY-88430", detail: "Recorded by hand while the terminal was down", amount: 8200, age: "Today" },
    { kind: "WEBHOOK_NOT_PROCESSED", ref: "PAY-88377", detail: "Gateway payment without a confirmed callback", amount: 5500, age: "2 days" },
    { kind: "DISPUTE", ref: "DSP-0012", detail: "Card dispute, evidence due 24 Dec", amount: 9800, age: "3 days" },
  ],
  openShifts: 1,
  shifts: [
    { shift: "Morning · 20 Dec", cashier: "Pooja Shetty", expected: 24500, counted: 24300, status: "WAITING_APPROVAL" },
    { shift: "Evening · 20 Dec", cashier: "Nikhil Kamath", expected: 18900, counted: 18900, status: "APPROVED" },
    { shift: "Night · 20 Dec", cashier: "Pooja Shetty", expected: 6200, counted: 6350, status: "WAITING_APPROVAL" },
  ],
  ageing: [
    { bucket: "0–30 days", amount: 184000 },
    { bucket: "31–60 days", amount: 62500 },
    { bucket: "61–90 days", amount: 21000 },
    { bucket: "90+ days", amount: 9400 },
  ],
  refunds: [
    { ref: "RF-0217", guest: "Lakshmi Iyer", amount: 3000, reason: "Cancelled 10 days before arrival", status: "REQUESTED", requestedBy: "Front office" },
    { ref: "RF-0215", guest: "Arjun Nair", amount: 1450, reason: "Charged twice for the minibar", status: "APPROVED", requestedBy: "Front office" },
    { ref: "RF-0211", guest: "Neha Gupta", amount: 6000, reason: "Advance for a shortened stay", status: "FAILED", requestedBy: "Reservations" },
  ],
};

export const MY_TICKETS: MyTicketsData = {
  name: "Ravi Kumar",
  department: "Electrical",
  tickets: [
    { number: "SR-2026-000418", priority: "P3", category: "Electrical", location: "Lobby", summary: "Two ceiling lights flickering",
      status: "ASSIGNED", resolveBy: "Tomorrow 10:00" },
    { number: "SR-2026-000421", priority: "P1", category: "Electrical", location: "Room 203 (occupied)", summary: "No power in the room",
      status: "ASSIGNED", resolveBy: "Today 14:10" },
    { number: "SR-2026-000409", priority: "P2", category: "AC / HVAC", location: "Room C2 · AC unit 1", summary: "AC not cooling",
      status: "IN_PROGRESS", resolveBy: "Today 13:30", overdue: true },
    { number: "SR-2026-000396", priority: "P2", category: "Electrical", location: "Pool deck", summary: "Underwater light not working",
      status: "ON_HOLD", resolveBy: "Paused", holdReason: "Waiting for the vendor" },
  ],
};

export const SPA_FACILITIES: SpaFacilitiesData = {
  businessDate: "Monday, 21 December (sample day)",
  therapists: [
    { name: "Divya Shenoy", appointments: [
      { time: "10:00", service: "Therapy A · 60 min", guest: "Ananya Rao (C2)", room: "Treatment room 1", status: "COMPLETED" },
      { time: "12:30", service: "Therapy B · 90 min", guest: "Kiran Patil (P1)", room: "Treatment room 1", status: "IN_PROGRESS" },
      { time: "16:00", service: "Therapy A · 60 min", guest: "Walk-in", room: "Treatment room 1", status: "BOOKED" },
    ] },
    { name: "Imran Sheikh", appointments: [
      { time: "11:00", service: "Couple therapy · 90 min", guest: "Priya Menon (203)", room: "Couple room", status: "NO_SHOW" },
      { time: "15:00", service: "Therapy C · 45 min", guest: "Member, Gold", room: "Treatment room 2", status: "CONFIRMED" },
    ] },
    { name: "Shalini Rao", appointments: [
      { time: "13:00", service: "Couple therapy · 90 min", guest: "Meera Kulkarni (C4)", room: "Couple room", status: "CONFIRMED" },
      { time: "17:30", service: "Therapy B · 90 min", guest: "Sandeep Joshi (106)", room: "Treatment room 2", status: "BOOKED" },
    ] },
  ],
  facilities: [
    { name: "Swimming pool", status: "OPEN", hours: "07:00–19:00", checkIns: 46, inside: 18, capacity: 40 },
    { name: "Kids pool", status: "OPEN", hours: "09:00–18:00", checkIns: 21, inside: 9, capacity: 15 },
    { name: "Gym", status: "OPEN", hours: "06:00–21:00", checkIns: 12, inside: 3, capacity: 12 },
    { name: "Zip line", status: "OPEN", hours: "10:00–17:00", checkIns: 18, inside: 4, capacity: 4, note: "Sessions · signed waiver needed" },
    { name: "Sky cycling", status: "MAINTENANCE", hours: "10:00–17:00", checkIns: 0, inside: 0, capacity: 2, note: "Ticket SR-2026-000402" },
    { name: "Indoor games", status: "OPEN", hours: "09:00–22:00", checkIns: 27, inside: 11, capacity: 30 },
    { name: "Rain dance", status: "CLOSED", hours: "Weekends 11:00–14:00", checkIns: 0, inside: 0, capacity: 60 },
  ],
  verification: {
    member: "Farah Siddiqui", number: "GHM-••••-2241", tier: "Gold", status: "ACTIVE", validTill: "31 Mar 2027",
    benefits: [
      { code: "C13", text: "20% discount on all therapies" },
      { code: "V14", text: "Buy one spa package, get one free (1 of 2 left)" },
    ],
  },
};

export const OWNER: OwnerData = {
  asOf: "Sample figures as of 07:00, Monday 21 December",
  trend: [
    { day: "Mon 7", occupancy: 58, adr: 6850, revpar: 3970 },
    { day: "Tue 8", occupancy: 61, adr: 6900, revpar: 4210 },
    { day: "Wed 9", occupancy: 66, adr: 7050, revpar: 4650 },
    { day: "Thu 10", occupancy: 72, adr: 7200, revpar: 5180 },
    { day: "Fri 11", occupancy: 79, adr: 7600, revpar: 6000 },
    { day: "Sat 12", occupancy: 84, adr: 7900, revpar: 6640 },
    { day: "Sun 13", occupancy: 81, adr: 7800, revpar: 6320 },
    { day: "Mon 14", occupancy: 63, adr: 6950, revpar: 4380 },
    { day: "Tue 15", occupancy: 60, adr: 6900, revpar: 4140 },
    { day: "Wed 16", occupancy: 65, adr: 7100, revpar: 4620 },
    { day: "Thu 17", occupancy: 71, adr: 7300, revpar: 5180 },
    { day: "Fri 18", occupancy: 80, adr: 7700, revpar: 6160 },
    { day: "Sat 19", occupancy: 88, adr: 8100, revpar: 7130 },
    { day: "Sun 20", occupancy: 90, adr: 8250, revpar: 7420 },
  ],
  revenue: [
    { category: "Rooms", monthToDate: 2486000, lastMonthSameDays: 2198000 },
    { category: "Dining", monthToDate: 812000, lastMonthSameDays: 776000 },
    { category: "Spa", monthToDate: 214000, lastMonthSameDays: 231000 },
    { category: "Facilities and activities", monthToDate: 168000, lastMonthSameDays: 142000 },
    { category: "Memberships", monthToDate: 450000, lastMonthSameDays: 375000 },
  ],
  ageing: ACCOUNTS.ageing,
  members: { active: 412, newThisMonth: 18, renewalsDue30Days: 23 },
  sourceShare: [
    { source: "Direct", percent: 38 },
    { source: "OTA A", percent: 27 },
    { source: "OTA B", percent: 14 },
    { source: "Members", percent: 15 },
    { source: "Walk-in", percent: 6 },
  ],
};
