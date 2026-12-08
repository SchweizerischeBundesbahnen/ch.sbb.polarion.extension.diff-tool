/**
 * The notice of a diff without differences. The merge pane shows it in place of its controls, since such a
 * diff has nothing to merge. The print rules keep it in a PDF export.
 */
export default function NoDifferences() {
  return (
    <div className="no-differences" role="status">
      <span>No differences</span>
    </div>
  );
}
