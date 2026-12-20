// Sample data for the role previews (2.2-P1, D-437). Made up: no real guest, booking, rate or tax. Names are invented,
// channels are generic ("OTA A"), and every figure is a fixed number, never computed from a rule.
import type { FrontDeskData } from "./types";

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
