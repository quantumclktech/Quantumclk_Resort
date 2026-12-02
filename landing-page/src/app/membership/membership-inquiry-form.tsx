"use client";

import { useState } from "react";
import { ArrowRight, ShieldCheck } from "../icons";
import { portalApi, InquiryError } from "../portal-client";
import { useSession } from "../guest-session";
import { RESORT_DESK } from "../member-benefits";
import { InquiryConsent, Honeypot } from "../inquiry-fields";

/* Membership interest → a MEMBERSHIP inquiry in the ERP sales queue (lead-service 2.6a-L0).
 * Until 2026-11-30 this form only pretended to submit (a timer); nothing reached the resort. */
export default function MembershipInquiryForm() {
  const [submitted, setSubmitted] = useState(false);
  const [loading, setLoading] = useState(false);
  const [reference, setReference] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [consent, setConsent] = useState(false);
  const [honeypot, setHoneypot] = useState("");
  const token = useSession()?.user?.token;
  const [formData, setFormData] = useState({
    name: "",
    contact: "",
    email: "",
    interest: "Family Stays & Vacation Privileges",
    groupType: "Individual / Family",
  });

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError(null);
    try {
      const record = await portalApi.submitInquiry({
        type: "MEMBERSHIP",
        consent,
        website: honeypot,
        name: formData.name.trim(),
        email: formData.email.trim(),
        phone: formData.contact.trim(),
        notes: `Interest: ${formData.interest}. Group: ${formData.groupType}.`,
      }, token);
      setReference(record.publicReference);
      setSubmitted(true);
    } catch (err) {
      setError(err instanceof InquiryError && err.status === 400 && Object.keys(err.fields).length > 0
        ? Object.values(err.fields).join(" ")
        : `We couldn't send this online right now. Please call ${RESORT_DESK.display} and we will help you.`);
    } finally {
      setLoading(false);
    }
  };

  if (submitted) {
    return (
      <div className="pre-opening-card is-success" aria-live="polite">
        <div className="pre-opening-success-badge">✓ Membership Registration Received</div>
        <h2>Thank you, {formData.name || "valued guest"}.</h2>
        <p className="pre-opening-lead">
          Your membership inquiry for <strong>{formData.interest}</strong> has reached our team.
          {reference && <> Your reference is <strong>{reference}</strong>.</>}
        </p>
        <p className="pre-opening-sub">
          A Golden Hills Club Relations Executive will contact you via {formData.contact || formData.email || "your provided contact"} with the complete digital voucher prospectus and charter enrollment kit.
        </p>
        <button
          type="button"
          onClick={() => { setSubmitted(false); setReference(null); }}
          className="pre-opening-reset-btn"
        >
          Submit another inquiry
        </button>
      </div>
    );
  }

  return (
    <div className="pre-opening-card" aria-labelledby="form-heading">
      <div className="pre-opening-header">
        <h3 id="form-heading" className="pre-opening-title">
          Charter Member Enrollment Form
        </h3>
        <p className="pre-opening-description">
          Receive priority allocation for the 180-voucher Golden Hills Privilege Club kit.
        </p>
      </div>

      <form onSubmit={handleSubmit} className="pre-opening-form">
        <div className="form-group">
          <label htmlFor="mem-name">Full Name *</label>
          <input
            id="mem-name"
            type="text"
            required
            placeholder="e.g. Ramesh Kulkarni"
            value={formData.name}
            onChange={(e) => setFormData({ ...formData, name: e.target.value })}
          />
        </div>

        <div className="form-group">
          <label htmlFor="mem-contact">WhatsApp / Phone Number *</label>
          <input
            id="mem-contact"
            type="tel"
            required
            placeholder="+91 98765 43210"
            value={formData.contact}
            onChange={(e) => setFormData({ ...formData, contact: e.target.value })}
          />
        </div>

        <div className="form-group">
          <label htmlFor="mem-email">Email Address *</label>
          <input
            id="mem-email"
            type="email"
            required
            placeholder="name@example.com"
            value={formData.email}
            onChange={(e) => setFormData({ ...formData, email: e.target.value })}
          />
        </div>

        <div className="form-group">
          <label htmlFor="mem-interest">Primary Privilege Interest</label>
          <select
            id="mem-interest"
            value={formData.interest}
            onChange={(e) => setFormData({ ...formData, interest: e.target.value })}
          >
            <option value="Family Stays & Vacation Privileges">Family Stays &amp; Vacation Privileges (12 Stay Vouchers)</option>
            <option value="Gourmet Dining & Sunday Brunches">Gourmet Dining &amp; Sunday Brunches (70 F&amp;B Benefits)</option>
            <option value="Day Outings & Weekend Recreation">Day Outings &amp; Weekend Recreation (25 Passes)</option>
            <option value="Celebrations & Banquet Hosting">Celebrations &amp; Banquet Hosting (Up to 6 Free Rooms)</option>
            <option value="Ayurvedic Spa & Wellness Rejuvenation">Ayurvedic Spa &amp; Wellness Rejuvenation</option>
            <option value="Complete All-Round Membership">Complete All-Round Membership (180 Total Privileges)</option>
          </select>
        </div>

        <InquiryConsent id="mem-consent" checked={consent} onChange={setConsent} />
        <Honeypot value={honeypot} onChange={setHoneypot} />
        {error && <p className="pre-opening-error" role="alert" style={{ color: "#b42318", fontSize: "14px", marginTop: "8px" }}>{error}</p>}

        <button
          type="submit"
          disabled={loading}
          className="pre-opening-submit-btn"
          style={{ width: "100%", justifyContent: "center", minHeight: "48px", marginTop: "12px" }}
        >
          {loading ? "Registering..." : "Submit Membership Inquiry"} <ArrowRight size={16} />
        </button>

        <p className="pre-opening-secure-note" style={{ display: "flex", alignItems: "center", gap: "6px", fontSize: "12px", color: "var(--color-muted)", marginTop: "12px" }}>
          <ShieldCheck size={14} /> Strict privacy: Your details will only be used by resort guest relations.
        </p>
      </form>
    </div>
  );
}

