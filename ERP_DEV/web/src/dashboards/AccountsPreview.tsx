// Accounts preview (2.2-P1). The reconciliation dashboard from the 2.5 plan §5.9 and the Accounts tiles from 2.9 §2.6:
// payments by method today, reconciliation exceptions, shift variances, outstanding by age (§5.7), refunds queue (§5.5).
// The real screens arrive with 2.5-B2 onwards. Variances are counted − expected of fixed sample figures, display only.
import { CircleAlert, Hourglass, ReceiptIndianRupee, Undo2, Wallet } from "lucide-react";
import { PAYMENT_METHOD, rupees } from "./labels";
import type { AccountsData, Tone } from "./types";
import { BarList, Card, ListCard, Pill, PreviewActions, StatRow, StatTile } from "./widgets";

const EXCEPTION: Record<AccountsData["exceptions"][number]["kind"], [Tone, string]> = {
  UNMATCHED_SETTLEMENT: ["bad", "Not in settlement"], WEBHOOK_NOT_PROCESSED: ["warn", "Callback missing"],
  MANUAL_TO_VERIFY: ["warn", "Verify manual entry"], DISPUTE: ["bad", "Dispute"],
};
const REFUND: Record<AccountsData["refunds"][number]["status"], [Tone, string]> = {
  REQUESTED: ["warn", "Waiting for approval"], APPROVED: ["info", "Approved, to pay"], FAILED: ["bad", "Failed"],
};
const AGE_TONE: Tone[] = ["info", "warn", "warn", "bad"];
const signed = (n: number) => (n === 0 ? rupees(0) : `${n > 0 ? "+" : "−"}${rupees(Math.abs(n))}`);

export function AccountsPreview({ data }: { data: AccountsData }) {
  const total = data.paymentsByMethod.reduce((s, p) => s + p.amount, 0);
  const outstanding = data.ageing.reduce((s, a) => s + a.amount, 0);
  const toApprove = data.shifts.filter((s) => s.status === "WAITING_APPROVAL").length;
  return (
    <>
      <p className="preview-date">{data.businessDate}</p>
      <StatRow label="Summary">
        <StatTile label="Collected today" value={rupees(total)} hint={`${data.paymentsByMethod.reduce((s, p) => s + p.count, 0)} payments`} />
        <StatTile label="Reconciliation exceptions" value={data.exceptions.length} tone={data.exceptions.length ? "bad" : "ok"} />
        <StatTile label="Shift variances to approve" value={toApprove} tone={toApprove ? "warn" : undefined} hint={`${data.openShifts} shift open`} />
        <StatTile label="Outstanding" value={rupees(outstanding)} />
        <StatTile label="Refunds in the queue" value={data.refunds.length} />
      </StatRow>

      <PreviewActions actions={["Import settlement file", "Record company payment", "Export GST summary"]} />

      <div className="preview-grid">
        <Card title="Payments by method today" icon={<Wallet size={18} aria-hidden="true" />}>
          <BarList label="Payments by method today" format={rupees}
            items={data.paymentsByMethod.map((p) => ({ label: `${PAYMENT_METHOD[p.method]} (${p.count})`, value: p.amount, tone: p.method === "MANUAL" ? "warn" : "info" }))} />
        </Card>
        <Card title="Outstanding by age" icon={<Hourglass size={18} aria-hidden="true" />}>
          <BarList label="Outstanding by age" format={rupees}
            items={data.ageing.map((a, i) => ({ label: a.bucket, value: a.amount, tone: AGE_TONE[i] }))} />
        </Card>
        <div className="preview-wide">
          <ListCard title="Reconciliation exceptions" icon={<CircleAlert size={18} aria-hidden="true" />}
            rows={data.exceptions} rowKey={(e) => e.ref}
            columns={[
              { header: "Item", cell: (e) => <>{e.ref}<span className="cell-sub">{e.detail}</span></> },
              { header: "Type", cell: (e) => <Pill tone={EXCEPTION[e.kind][0]}>{EXCEPTION[e.kind][1]}</Pill> },
              { header: "Amount", cell: (e) => rupees(e.amount), align: "right" },
              { header: "Age", cell: (e) => e.age, align: "right" },
            ]} />
        </div>
        <ListCard title="Shift variances" icon={<ReceiptIndianRupee size={18} aria-hidden="true" />}
          rows={data.shifts} rowKey={(s) => s.shift}
          columns={[
            { header: "Shift", cell: (s) => <>{s.shift}<span className="cell-sub">{s.cashier}</span></> },
            { header: "Expected", cell: (s) => rupees(s.expected), align: "right" },
            { header: "Counted", cell: (s) => rupees(s.counted), align: "right" },
            { header: "Variance", cell: (s) => signed(s.counted - s.expected), align: "right" },
            { header: "Status", cell: (s) => s.status === "APPROVED" ? <Pill tone="ok">Approved</Pill> : <Pill tone="warn">Manager approval</Pill> },
          ]} />
        <ListCard title="Refunds queue" icon={<Undo2 size={18} aria-hidden="true" />}
          rows={data.refunds} rowKey={(r) => r.ref}
          columns={[
            { header: "Refund", cell: (r) => <>{r.ref} · {r.guest}<span className="cell-sub">{r.reason}</span></> },
            { header: "Amount", cell: (r) => rupees(r.amount), align: "right" },
            { header: "Status", cell: (r) => <Pill tone={REFUND[r.status][0]}>{REFUND[r.status][1]}</Pill> },
          ]} />
      </div>
    </>
  );
}
