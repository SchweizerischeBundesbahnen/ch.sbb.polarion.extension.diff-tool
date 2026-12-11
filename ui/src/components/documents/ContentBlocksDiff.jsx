import DiffViewer from "@/components/diff/DiffViewer";

export default function ContentBlocksDiff({label, kind, oldValue, newValue, selected, selectedCallback}) {
  const wiki = kind === "WIKI";

  return (
      <div className={`content-block ${wiki ? "content-block-wiki" : "content-block-text"}`}>
        {wiki && <span className="content-block-kind">Wiki block</span>}
        <DiffViewer oldValue={oldValue} newValue={newValue} style={{
          position: "relative"
        }}>
          <label className="merge-ticker">
            <span className="form-check">
              <input className="form-check-input" type="checkbox" checked={selected} onChange={selectedCallback}
                     aria-label={label} />
            </span>
          </label>
        </DiffViewer>
      </div>
  );
}
