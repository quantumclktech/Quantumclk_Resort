// Display names for the codes the previews use (from the 2.3 / 2.4 plans). The real screens will share these.
import type { HkTaskType, HkZone, PaymentMethod } from "./types";

export const TASK_TYPE: Record<HkTaskType, string> = {
  CHECKOUT_CLEAN: "Check-out clean", DAILY_SERVICE: "Daily service", TOUCH_UP: "Touch-up", DEEP_CLEAN: "Deep clean",
  AFTER_BLOCK_CLEAN: "After-block clean", INSPECTION: "Inspection", WELCOME_AMENITY: "Welcome amenity",
};
export const ZONE: Record<HkZone, string> = { MAIN_BUILDING: "Main building", COTTAGE_ZONE: "Cottages" };

/** Indian-grouped rupees for sample figures, e.g. ₹12,500. Display only; nothing is calculated. */
export const rupees = (n: number) => `₹${n.toLocaleString("en-IN")}`;

/** Payment methods as the cashier shift and reconciliation screens name them (2.5 §5.3, §5.8). */
export const PAYMENT_METHOD: Record<PaymentMethod, string> = {
  CASH: "Cash", TERMINAL_CARD: "Terminal · card", TERMINAL_UPI: "Terminal · UPI", GATEWAY: "Online gateway",
  MANUAL: "Recorded by hand",
};
