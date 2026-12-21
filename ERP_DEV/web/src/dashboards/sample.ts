// Sample data for the role previews (2.2-P1, D-437). Made up: no real guest, booking, rate or tax. Names are invented,
// channels are generic ("OTA A"), and every figure is a fixed number, never computed from a rule.
import type { FrontDeskData, HousekeepingData, MyTasksData, ReservationsData } from "./types";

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
