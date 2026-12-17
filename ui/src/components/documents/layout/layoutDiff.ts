/**
 * The model of the Layout diff (POST /diff/documents-layout) and the pure functions the view and the merge build on.
 * The left document is the source, the right one the target.
 */

export type LayoutDiffStatus = 'SAME' | 'ADDED' | 'REMOVED' | 'MODIFIED' | 'MOVED';

export interface LayoutField {
  token: string;
  fieldId: string;
  name: string | null;
  renderType: string | null;
  linkRoles: string[] | null;
  noStructure: boolean;
}

/**
 * One row of a field list. Fields are matched by field, so a field present in both documents is on one row, unless
 * it moved: then it has two rows, one where the source has it and one where the target has it, with the same key.
 */
export interface LayoutFieldPair {
  /** Identifies the difference, e.g. 'fieldsAtEnd/status'; both rows of a moved field have the same key. */
  key: string;
  /** Where the source has the field; for the target row of a field moved between lists, in the list `movedGroup` names. */
  leftPosition: number | null;
  /** Where the target has the field; for the source row of a field moved between lists, in the list `movedGroup` names. */
  rightPosition: number | null;
  leftField: LayoutField | null;
  rightField: LayoutField | null;
  status: LayoutDiffStatus;
  /** For a field moved between the fields at start and at end: the list of the other row of the move. */
  movedGroup: string | null;
  /** The two entries render differently: for a moved field, besides its place. */
  modified: boolean;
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

/**
 * What one checkbox of the view selects. A whole layout is selected when only one document has it. A field difference
 * is selected by its key, so both rows of a moved field select the same difference.
 */
export interface LayoutSelection {
  typeId: string;
  kind: 'layout' | LayoutProperty | 'field';
  key?: string;
}

/** One entry of POST /merge/documents-layout. */
export interface LayoutMergeSelection {
  typeId: string;
  label: boolean;
  layouter: boolean;
  fieldsAtEndAsTable: boolean;
  hidden: boolean;
  noPageBreak: boolean;
  fields: string[];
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
  const fieldKeys = new Set<string>();
  FIELD_GROUPS.forEach(({ key }) =>
    fieldPairs(pair, key)
      .filter((field) => field.status !== 'SAME')
      .forEach((field) => fieldKeys.add(field.key)),
  );
  fieldKeys.forEach((key) => items.push({ typeId: pair.typeId, kind: 'field', key: key }));
  return items;
};

export const pairDiffers = (pair: LayoutsPair): boolean => selectableItems(pair).length > 0;

export const selectionIndex = (selection: LayoutSelection): string =>
  `${selection.typeId}|${selection.kind}|${selection.key ?? ''}`;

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
        fields: [],
      };
      byType.set(selection.typeId, merge);
    }
    if (isLayoutProperty(selection.kind)) {
      merge[selection.kind] = true;
    } else if (selection.kind === 'field' && selection.key !== undefined) {
      merge.fields.push(selection.key);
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

export interface RowHtml {
  left: string;
  right: string;
  unified: string;
}

const removedHtml = (text: string): string => `<span class="diff-html-removed">${escapeHtml(text)}</span>`;

const addedHtml = (text: string): string => `<span class="diff-html-added">${escapeHtml(text)}</span>`;

const movedHtml = (text: string): string => `<span class="layout-moved">${escapeHtml(text)}</span>`;

const numbered = (position: number | null, html: string): string =>
  position === null ? html : `${position + 1}. ${html}`;

/** "4", or "1 in Fields at end" for a field moved between lists: the end of "moved to position ...". */
const placeOf = (position: number | null, movedGroup: string | null): string => {
  const number = position === null ? '' : String(position + 1);
  const group = FIELD_GROUPS.find(({ key }) => key === movedGroup);
  return movedGroup ? `${number} in ${group ? group.label : movedGroup}` : number;
};

/**
 * The HTML of a field row for the left side, the right side and the unified view. Each side numbers the fields of its
 * own list. The unified view numbers the fields of the source, so a field only the target has is not numbered.
 * <p>
 * A moved field shows where the other document has it: the source row "moved to" the position of the target, the
 * target row "moved from" the position of the source. If its entry differs too, it is marked like a modified one.
 */
export const fieldRowHtml = (field: LayoutFieldPair): RowHtml => {
  const left = field.leftField ? fieldLabel(field.leftField) : '';
  const right = field.rightField ? fieldLabel(field.rightField) : '';
  switch (field.status) {
    case 'SAME':
      return {
        left: numbered(field.leftPosition, escapeHtml(left)),
        right: numbered(field.rightPosition, escapeHtml(right)),
        unified: numbered(field.leftPosition, escapeHtml(left)),
      };
    case 'MODIFIED':
      return {
        left: numbered(field.leftPosition, removedHtml(left)),
        right: numbered(field.rightPosition, addedHtml(right)),
        unified: numbered(field.leftPosition, `${removedHtml(left)} ${addedHtml(right)}`),
      };
    case 'ADDED':
      return {
        left: numbered(field.leftPosition, removedHtml(left)),
        right: '',
        unified: numbered(field.leftPosition, removedHtml(left)),
      };
    case 'REMOVED':
      return { left: '', right: numbered(field.rightPosition, addedHtml(right)), unified: addedHtml(right) };
    case 'MOVED':
    default:
      return movedRowHtml(field, left, right);
  }
};

const movedRowHtml = (field: LayoutFieldPair, left: string, right: string): RowHtml => {
  if (field.leftField) {
    const content = field.modified ? removedHtml(left) : escapeHtml(left);
    const movedTo = movedHtml(`moved to position ${placeOf(field.rightPosition, field.movedGroup)}`);
    return {
      left: numbered(field.leftPosition, content),
      right: movedTo,
      unified: `${numbered(field.leftPosition, content)} ${movedTo}`,
    };
  }
  const content = field.modified ? addedHtml(right) : escapeHtml(right);
  const movedFrom = movedHtml(`moved from position ${placeOf(field.leftPosition, field.movedGroup)}`);
  return {
    left: movedFrom,
    right: numbered(field.rightPosition, content),
    unified: `${content} ${movedFrom}`,
  };
};

/** The name of a field for a checkbox label: its name, or its ID if it has none. */
export const fieldName = (field: LayoutFieldPair): string => {
  const entry = field.leftField ?? field.rightField;
  return entry ? (entry.name ?? entry.fieldId) : field.key;
};
