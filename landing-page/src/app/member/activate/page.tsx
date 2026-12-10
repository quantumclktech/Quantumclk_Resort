import { redirect } from "next/navigation";

/* Old welcome-email link from the Keycloak period (/member/activate?t=<one-time token>, D-121). Members now sign in
 * with a WhatsApp code or Google (2.0-I6a), so the link simply opens the membership page and its sign-in (D-387). */
export default function ActivatePage() {
  redirect("/membership#your-card");
}
