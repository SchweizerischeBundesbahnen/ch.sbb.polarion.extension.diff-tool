import { useContext } from 'react';
import * as DiffViewModes from '@/DiffViewModes';
import AppContext from '@/components/AppContext';
import DiffViewer from '@/components/diff/DiffViewer';
import {
  FIELD_GROUPS,
  type LayoutFieldPair,
  type LayoutSelection,
  type LayoutsPair,
  fieldLabel,
  isPaired,
  layouterLabel,
  tableLabel,
  valueHtml,
} from '@/components/documents/layout/layoutDiff';

interface ViewerContext {
  state: { diffViewMode: string };
}

export interface LayoutSelectionState {
  isSelected: (selection: LayoutSelection) => boolean;
  toggle: (selection: LayoutSelection) => void;
}

interface TickerProps {
  label: string;
  selection: LayoutSelection | null;
  selectionState: LayoutSelectionState;
}

/** The checkbox of a difference, or the empty ticker column of a row without one, so all rows line up. */
function Ticker({ label, selection, selectionState }: TickerProps) {
  if (!selection) {
    return <span className="merge-ticker" aria-hidden="true" />;
  }
  return (
    <label className="merge-ticker">
      <span className="form-check">
        <input
          className="form-check-input"
          type="checkbox"
          checked={selectionState.isSelected(selection)}
          onChange={() => selectionState.toggle(selection)}
          aria-label={label}
        />
      </span>
    </label>
  );
}

interface RowProps {
  html: string;
  label: string;
  selection: LayoutSelection | null;
  selectionState: LayoutSelectionState;
  testId: string;
}

function LayoutRow({ html, label, selection, selectionState, testId }: RowProps) {
  const selected = selection !== null && selectionState.isSelected(selection);
  return (
    <div className={`layout-row${selected ? ' selected' : ''}`} data-testid={testId}>
      <DiffViewer oldValue={html} newValue={html} unifiedValue={html} style={{ position: 'relative' }}>
        <Ticker label={label} selection={selection} selectionState={selectionState} />
      </DiffViewer>
    </div>
  );
}

interface LayoutPairDiffProps {
  pair: LayoutsPair;
  selectionState: LayoutSelectionState;
}

/**
 * The layouts of one work item type in both documents: the layouter, the table flag and the three field lists, each
 * field matched by position. A row which differs has a checkbox, unless only one document has the layout: then the
 * layout is selected as a whole, in the pair header.
 */
export default function LayoutPairDiff({ pair, selectionState }: LayoutPairDiffProps) {
  const context = useContext(AppContext) as unknown as ViewerContext;
  const unified = context.state.diffViewMode === DiffViewModes.UNIFIED;
  const paired = isPaired(pair);
  const typeLabel = pair.typeName === pair.typeId ? pair.typeId : `${pair.typeName} (${pair.typeId})`;

  const rowSelection = (kind: LayoutSelection['kind'], differs: boolean, position?: number): LayoutSelection | null =>
    paired && differs ? { typeId: pair.typeId, kind: kind, position: position } : null;

  const layoutSelection: LayoutSelection | null = paired ? null : { typeId: pair.typeId, kind: 'layout' };
  const layoutLabel = pair.leftPresent
    ? `Select the layout of ${typeLabel} for creation in the target`
    : `Select the layout of ${typeLabel} for deletion from the target`;
  const pairSelected = layoutSelection !== null && selectionState.isSelected(layoutSelection);

  const sideHeader = (present: boolean, side: string) => (
    <div className={`wi-header col collapsed-border ${side}`} data-testid={`${side}-layout-type`}>
      {present ? typeLabel : <span className="layout-missing">&ndash;</span>}
    </div>
  );

  const fieldRow = (group: (typeof FIELD_GROUPS)[number], field: LayoutFieldPair) => (
    <LayoutRow
      key={`${group.key}-${field.position}`}
      html={valueHtml(
        `${field.position + 1}.`,
        field.leftField ? fieldLabel(field.leftField) : null,
        field.rightField ? fieldLabel(field.rightField) : null,
        field.status,
      )}
      label={`Select ${group.label.toLowerCase()} position ${field.position + 1} of ${typeLabel} for merge`}
      selection={rowSelection(group.key, field.status !== 'SAME', field.position)}
      selectionState={selectionState}
      testId={`${pair.typeId}-${group.key}-${field.position}`}
    />
  );

  return (
    <div
      className={`wi-diff container-fluid g-0 layout-diff${pairSelected ? ' selected' : ''}`}
      data-testid={`layout-${pair.typeId}`}
    >
      {unified ? (
        <div className="header row g-0 unified">
          <Ticker label={layoutLabel} selection={layoutSelection} selectionState={selectionState} />
          <div className="wi-header unified col collapsed-border" data-testid="unified-layout-type">
            <span className="wi-title">{typeLabel}</span>
            {pair.leftPresent && !pair.rightPresent && <span className="wi-tag only-in-source">Only in source</span>}
            {!pair.leftPresent && pair.rightPresent && <span className="wi-tag only-in-target">Only in target</span>}
          </div>
        </div>
      ) : (
        <div className="header row g-0">
          <Ticker label={layoutLabel} selection={layoutSelection} selectionState={selectionState} />
          {sideHeader(pair.leftPresent, 'left')}
          {sideHeader(pair.rightPresent, 'right')}
        </div>
      )}

      <LayoutRow
        html={valueHtml(
          'Content:',
          layouterLabelOrNull(pair.layouter.left),
          layouterLabelOrNull(pair.layouter.right),
          pair.layouter.status,
        )}
        label={`Select the content of ${typeLabel} for merge`}
        selection={rowSelection('layouter', pair.layouter.status !== 'SAME')}
        selectionState={selectionState}
        testId={`${pair.typeId}-layouter`}
      />
      <LayoutRow
        html={valueHtml(
          'Fields at end as table:',
          pair.fieldsAtEndAsTable.left === null ? null : tableLabel(pair.fieldsAtEndAsTable.left),
          pair.fieldsAtEndAsTable.right === null ? null : tableLabel(pair.fieldsAtEndAsTable.right),
          pair.fieldsAtEndAsTable.status,
        )}
        label={`Select fields at end as table of ${typeLabel} for merge`}
        selection={rowSelection('fieldsAtEndAsTable', pair.fieldsAtEndAsTable.status !== 'SAME')}
        selectionState={selectionState}
        testId={`${pair.typeId}-fieldsAtEndAsTable`}
      />

      {FIELD_GROUPS.filter((group) => (pair[group.key] ?? []).length > 0).map((group) => (
        <div key={group.key} className="layout-group" data-testid={`${pair.typeId}-${group.key}`}>
          <div className="layout-group-label">{group.label}</div>
          {pair[group.key].map((field) => fieldRow(group, field))}
        </div>
      ))}
    </div>
  );
}

const layouterLabelOrNull = (layouter: string | null): string | null =>
  layouter === null ? null : layouterLabel(layouter);
