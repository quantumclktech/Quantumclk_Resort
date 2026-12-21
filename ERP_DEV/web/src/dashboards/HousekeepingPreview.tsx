// Housekeeping Supervisor preview (2.2-P1). The HK dashboard and lost & found register from the 2.4 plan §4.3;
// statuses from §4.1–4.2. The real screens arrive with 2.3-M5.
import { ClipboardCheck, Map as MapIcon, PackageSearch, Siren, Users } from "lucide-react";
import { TASK_TYPE, ZONE } from "./labels";
import type { HousekeepingData, Tone } from "./types";
import { AlertList, BarList, Card, ListCard, Pill, PreviewActions, StatRow, StatTile } from "./widgets";

const FOUND: Record<HousekeepingData["lostFound"][number]["status"], [Tone, string]> = {
  FOUND: ["warn", "Found"], STORED: ["info", "Stored"], RETURNED: ["ok", "Returned"],
};

export function HousekeepingPreview({ data }: { data: HousekeepingData }) {
  const c = data.counts;
  return (
    <>
      <StatRow label="Tasks by status">
        <StatTile label="Open" value={c.open} tone={c.open ? "warn" : undefined} hint="not yet assigned" />
        <StatTile label="Assigned" value={c.assigned} />
        <StatTile label="In progress" value={c.inProgress} />
        <StatTile label="Done today" value={c.done} tone="ok" />
        <StatTile label="Waiting for inspection" value={c.waitingInspection} />
      </StatRow>

      <PreviewActions actions={["Assign tasks", "New task", "Log found item"]} />

      <div className="preview-grid">
        <Card title="Urgent rooms" icon={<Siren size={18} aria-hidden="true" />}>
          <AlertList label="Urgent rooms" items={data.urgent.map((u) => ({ tone: "bad", text: `Room ${u.room}: ${u.reason}` }))} />
        </Card>
        <ListCard title="Tasks by zone" icon={<MapIcon size={18} aria-hidden="true" />}
          rows={data.byZone} rowKey={(z) => z.zone}
          columns={[
            { header: "Zone", cell: (z) => ZONE[z.zone] },
            { header: "Open", cell: (z) => z.open, align: "right" },
            { header: "Assigned", cell: (z) => z.assigned, align: "right" },
            { header: "In progress", cell: (z) => z.inProgress, align: "right" },
            { header: "Done", cell: (z) => z.done, align: "right" },
          ]} />
        <ListCard title="Waiting for inspection" icon={<ClipboardCheck size={18} aria-hidden="true" />}
          rows={data.inspections} rowKey={(i) => i.room}
          columns={[
            { header: "Room", cell: (i) => i.room },
            { header: "Task", cell: (i) => TASK_TYPE[i.type] },
            { header: "Cleaned by", cell: (i) => i.cleanedBy },
            { header: "Finished", cell: (i) => i.finished, align: "right" },
          ]} />
        <Card title="Staff load" icon={<Users size={18} aria-hidden="true" />}>
          <BarList label="Staff load" format={(v) => `${v} tasks`}
            items={data.staffLoad.map((s) => ({ label: `${s.name} · ${ZONE[s.zone]}`, value: s.tasks }))} />
        </Card>
        <div className="preview-wide">
          <ListCard title="Lost and found" icon={<PackageSearch size={18} aria-hidden="true" />}
            rows={data.lostFound} rowKey={(l) => l.item}
            columns={[
              { header: "Item", cell: (l) => l.item },
              { header: "Found in", cell: (l) => l.foundIn },
              { header: "Found by", cell: (l) => l.foundBy },
              { header: "Status", cell: (l) => <Pill tone={FOUND[l.status][0]}>{FOUND[l.status][1]}</Pill> },
            ]} />
        </div>
      </div>
    </>
  );
}
