/**
 * The model of the Layout diff (POST /diff/documents-layout) and the pure functions the view and the merge build on.
 * The left document is the source, the right one the target.
 */

export type LayoutDiffStatus = 'SAME' | 'ADDED' | 'REMOVED' | 'MODIFIED';

export interface LayoutField {
  token: string;
  fieldId: string;
  name: string | null;
  renderType: string | null;
  linkRoles: string[] | null;
  noStructure: boolean;
}

export interface LayoutFieldPair {
  position: number;
  leftField: LayoutField | null;
  rightField: LayoutField | null;
  status: LayoutDiffStatus;
}

export interface LayoutValuePair {
  left: string | null;
  right: string | null;
  status: LayoutDiffStatus;
}

export interface LayoutsPair {
  typeId: string;
  typeName: string;
  leftPresent: boolean;
  rightPresent: boolean;
  label: LayoutValuePair;
  layouter: LayoutValuePair;
  fieldsAtEndAsTable: LayoutValuePair;
  hidden: LayoutValuePair;
  noPageBreak: LayoutValuePair;
  fieldsAtStart: LayoutFieldPair[];
  fieldsAtEnd: LayoutFieldPair[];
  sidebarFields: LayoutFieldPair[];
}

export type LayoutProperty = 'label' | 'layouter' | 'fieldsAtEndAsTable' | 'hidden' | 'noPageBreak';

export type FieldGroup = 'fieldsAtStart' | 'fieldsAtEnd' | 'sidebarFields';

export const FIELD_GROUPS: { key: FieldGroup; label: string }[] = [
  { key: 'fieldsAtStart', label: 'Fields at start' },
  { key: 'fieldsAtEnd', label: 'Fields at end' },
  { key: 'sidebarFields', label: 'Fields in sidebar' },
];

/** What one checkbox of the view selects. A whole layout is selected when only one document has it. */
export interface LayoutSelection {
  typeId: string;
  kind: 'layout' | LayoutProperty | FieldGroup;
  position?: number;
}

/** One entry of POST /merge/documents-layout. */
export interface LayoutMergeSelection {
  typeId: string;
  label: boolean;
  layouter: boolean;
  fieldsAtEndAsTable: boolean;
  hidden: boolean;
  noPageBreak: boolean;
  fieldsAtStart: number[];
  fieldsAtEnd: number[];
  sidebarFields: number[];
}

// Labels of Polarion's Work Item Presentation dialog; to be confirmed against the dialog
const LAYOUTER_LABELS: Record<string, string> = {
  title: 'Title',
  paragraph: 'Description',
  section: 'Title and Description',
  titleTestSteps: 'Title and Test Steps',
  titleDescTestSteps: 'Title, Description and Test Steps',
};

const RENDER_TYPE_LABELS: Record<string, string> = {
  image: 'Icon',
  text: 'Text',
  'image-text': 'Icon and Text',
  'text-image': 'Text and Icon',
  'image-text-bg-color': 'Icon, Text and Background Color',
  'short-text': 'Short Text',
  'image-short-text': 'Icon and Short Text',
  'text/description': 'Text and Description',
};

export const isPaired = (pair: LayoutsPair): boolean => pair.leftPresent && pair.rightPresent;

const fieldPairs = (pair: LayoutsPair, group: FieldGroup): LayoutFieldPair[] => pair[group] ?? [];

/** The differences of a pair, as the checkboxes which select them. */
export const selectableItems = (pair: LayoutsPair): LayoutSelection[] => {
  if (!isPaired(pair)) {
    return [{ typeId: pair.typeId, kind: 'layout' }];
  }
  const items: LayoutSelection[] = LAYOUT_PROPERTIES.filter(({ key }) => pair[key].status !== 'SAME').map(
    ({ key }) => ({
      typeId: pair.typeId,
      kind: key,
    }),
  );
  FIELD_GROUPS.forEach(({ key }) =>
    fieldPairs(pair, key)
      .filter((field) => field.status !== 'SAME')
      .forEach((field) => items.push({ typeId: pair.typeId, kind: key, position: field.position })),
  );
  return items;
};

export const pairDiffers = (pair: LayoutsPair): boolean => selectableItems(pair).length > 0;

export const selectionIndex = (selection: LayoutSelection): string =>
  `${selection.typeId}|${selection.kind}|${selection.position ?? ''}`;

/** Groups the selected items by type, as the merge endpoint expects them. */
export const toMergeSelections = (selections: LayoutSelection[]): LayoutMergeSelection[] => {
  const byType = new Map<string, LayoutMergeSelection>();
  selections.forEach((selection) => {
    let merge = byType.get(selection.typeId);
    if (!merge) {
      merge = {
        typeId: selection.typeId,
        label: false,
        layouter: false,
        fieldsAtEndAsTable: false,
        hidden: false,
        noPageBreak: false,
        fieldsAtStart: [],
        fieldsAtEnd: [],
        sidebarFields: [],
      };
      byType.set(selection.typeId, merge);
    }
    if (isLayoutProperty(selection.kind)) {
      merge[selection.kind] = true;
    } else if (selection.kind !== 'layout' && selection.position !== undefined) {
      merge[selection.kind].push(selection.position);
    }
  });
  return Array.from(byType.values());
};

export const layouterLabel = (layouter: string | null): string => {
  if (!layouter) {
    return 'none';
  }
  const label = LAYOUTER_LABELS[layouter];
  return label ? `${label} (${layouter})` : layouter;
};

export const tableLabel = (asTable: string | null): string => (asTable === 'true' ? 'yes' : 'no');

/** The values of a layout other than its field lists, in the order of the view, each with how it is shown. */
export const LAYOUT_PROPERTIES: { key: LayoutProperty; label: string; format: (value: string) => string }[] = [
  { key: 'label', label: 'Label', format: (value) => value || 'none' },
  { key: 'layouter', label: 'Content', format: layouterLabel },
  { key: 'fieldsAtEndAsTable', label: 'Fields at end as table', format: tableLabel },
  { key: 'hidden', label: 'Hidden', format: tableLabel },
  { key: 'noPageBreak', label: 'No page breaks', format: tableLabel },
];

const isLayoutProperty = (kind: LayoutSelection['kind']): kind is LayoutProperty =>
  LAYOUT_PROPERTIES.some(({ key }) => key === kind);

/** "Status (status), Icon and Text", with the link role filter of 'linkedWorkItems' when it has one. */
export const fieldLabel = (field: LayoutField): string => {
  // A field the project does not define has no name. Some have their ID as their name: it is not repeated.
  const parts = [field.name && field.name !== field.fieldId ? `${field.name} (${field.fieldId})` : field.fieldId];
  if (field.renderType) {
    parts.push(RENDER_TYPE_LABELS[field.renderType] ?? field.renderType);
  }
  if (field.linkRoles && field.linkRoles.length > 0) {
    parts.push(`roles: ${field.linkRoles.join(', ')}`);
  }
  if (field.noStructure) {
    parts.push('no-structure');
  }
  return parts.join(', ');
};

export const escapeHtml = (text: string): string =>
  text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');

/**
 * One HTML for both sides and the unified view, in the classes of the server's diffs: the source value is marked as
 * removed, the target value as added. The left side hides what is added, the right side what is removed.
 */
export const valueHtml = (
  prefix: string,
  left: string | null,
  right: string | null,
  status: LayoutDiffStatus,
): string => {
  const start = prefix ? `${escapeHtml(prefix)} ` : '';
  if (status === 'SAME') {
    return start + escapeHtml(left ?? '');
  }
  const removed = left === null ? '' : `<span class="diff-html-removed">${escapeHtml(left)}</span>`;
  const added = right === null ? '' : `<span class="diff-html-added">${escapeHtml(right)}</span>`;
  return start + [removed, added].filter(Boolean).join(' ');
};
