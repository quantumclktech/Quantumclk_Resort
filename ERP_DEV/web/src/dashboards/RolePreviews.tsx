// Role previews page (2.2-P1, D-437): #previews lists them, #previews/<slug> opens one. Sample data only; no request.
import { useEffect, useState } from "react";
import { ArrowLeft, ArrowRight } from "lucide-react";
import { ROLE_PREVIEWS, type RolePreview } from "./registry";
import { PreviewBanner } from "./widgets";

export function RolePreviews({ role }: { role: string | undefined }) {
  const preview = ROLE_PREVIEWS.find((p) => p.slug === role);
  return preview ? <PreviewPage key={preview.slug} preview={preview} /> : <PreviewList />;
}

function PreviewList() {
  return (
    <section className="dash">
      <header className="page-head">
        <p className="page-kicker">Design preview · not connected</p>
        <h1>Role previews</h1>
        <p>What each role will see once its module is built. These use sample data and change nothing.</p>
      </header>
      <ul className="preview-list">
        {ROLE_PREVIEWS.map((p) => (
          <li key={p.slug}>
            <a href={`#previews/${p.slug}`} className="preview-link">
              <strong>{p.title}</strong>
              <span>{p.summary}</span>
              <span className="preview-unit">Arrives with {p.unit}</span>
              <ArrowRight size={16} aria-hidden="true" className="dash-figure-arrow" />
            </a>
          </li>
        ))}
      </ul>
    </section>
  );
}

function PreviewPage({ preview }: { preview: RolePreview<unknown> }) {
  const [data, setData] = useState<unknown>(null);
  useEffect(() => {
    let live = true;
    preview.data.load().then((d) => { if (live) setData(d); });
    return () => { live = false; };
  }, [preview]);
  const View = preview.View;
  return (
    <section className="dash">
      <a href="#previews" className="preview-back"><ArrowLeft size={16} aria-hidden="true" /> All role previews</a>
      <header className="page-head">
        <p className="page-kicker">{preview.role} · layout from {preview.source}</p>
        <h1>{preview.title}</h1>
      </header>
      <PreviewBanner unit={preview.unit} />
      {data === null ? <p>Loading…</p> : <View data={data as never} />}
    </section>
  );
}
