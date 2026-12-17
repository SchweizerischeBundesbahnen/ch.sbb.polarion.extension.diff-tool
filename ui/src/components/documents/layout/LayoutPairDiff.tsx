import { useContext } from 'react';
import * as DiffViewModes from '@/DiffViewModes';
import AppContext from '@/components/AppContext';
import DiffViewer from '@/components/diff/DiffViewer';
import {
  FIELD_GROUPS,
  LAYOUT_PROPERTIES,
  type LayoutFieldPair,
  type LayoutSelection,
  type LayoutsPair,
  type RowHtml,
  fieldName,
  fieldRowHtml,
  isPaired,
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
  html: RowHtml;
  className?: string;
  label: string;
  selection: LayoutSelection | null;
  selectionState: LayoutSelectionState;
  testId: string;
}

function LayoutRow({ html, className, label, selection, selectionState, testId }: RowProps) {
  const selected = selection !== null && selectionState.isSelected(selection);
  return (
    <div className={`layout-row${className ? ` ${className}` : ''}${selected ? ' selected' : ''}`} data-testid={testId}>
      <DiffViewer
        oldValue={html.left}
        newValue={html.right}
        unifiedValue={html.unified}
        style={{ position: 'relative' }}
      >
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
 * The layouts of one work item type in both documents: the layout properties and the three field lists, each field
 * matched by field. A row which differs has a checkbox, unless only one document has the layout: then the layout is
 * selected as a whole, in the pair header. A moved field has two rows, whose checkboxes select the same difference.
 */
export default function LayoutPairDiff({ pair, selectionState }: LayoutPairDiffProps) {
  const context = useContext(AppContext) as unknown as ViewerContext;
  const unified = context.state.diffViewMode === DiffViewModes.UNIFIED;
  const paired = isPaired(pair);
  const typeLabel = pair.typeName === pair.typeId ? pair.typeId : `${pair.typeName} (${pair.typeId})`;

  const rowSelection = (kind: LayoutSelection['kind'], differs: boolean, key?: string): LayoutSelection | null =>
    paired && differs ? { typeId: pair.typeId, kind: kind, key: key } : null;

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

  const fieldRow = (group: (typeof FIELD_GROUPS)[number], field: LayoutFieldPair) => {
    const moved = field.status === 'MOVED';
    // The two rows of a moved field: where the source has it and where the target has it
    const side = field.leftField ? 'source' : 'target';
    const what = `${fieldName(field)} in ${group.label.toLowerCase()} of ${typeLabel}`;
    return (
      <LayoutRow
        key={`${field.key}|${side}`}
        html={fieldRowHtml(field)}
        className={moved ? `moved ${side}` : undefined}
        label={moved ? `Select the move of ${what} for merge, at its ${side} position` : `Select ${what} for merge`}
        selection={rowSelection('field', field.status !== 'SAME', field.key)}
        selectionState={selectionState}
        testId={`${pair.typeId}-${field.key}${moved ? `-${side}` : ''}`}
      />
    );
  };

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

      <div className="layout-group-label" data-testid={`${pair.typeId}-properties`}>
        Layout properties
      </div>
      {LAYOUT_PROPERTIES.map((property) => (
        <LayoutRow
          key={property.key}
          html={sameHtml(
            valueHtml(
              `${property.label}:`,
              formatOrNull(pair[property.key].left, property.format),
              formatOrNull(pair[property.key].right, property.format),
              pair[property.key].status,
            ),
          )}
          label={`Select ${property.label} of ${typeLabel} for merge`}
          selection={rowSelection(property.key, pair[property.key].status !== 'SAME')}
          selectionState={selectionState}
          testId={`${pair.typeId}-${property.key}`}
        />
      ))}

      {FIELD_GROUPS.filter((group) => (pair[group.key] ?? []).length > 0).map((group) => (
        <div key={group.key} className="layout-group" data-testid={`${pair.typeId}-${group.key}`}>
          <div className="layout-group-label">{group.label}</div>
          {pair[group.key].map((field) => fieldRow(group, field))}
        </div>
      ))}
    </div>
  );
}

const formatOrNull = (value: string | null, format: (value: string) => string): string | null =>
  value === null ? null : format(value);

/** A value row has one HTML for both sides: each side hides the part of the other one. */
const sameHtml = (html: string): RowHtml => ({ left: html, right: html, unified: html });
