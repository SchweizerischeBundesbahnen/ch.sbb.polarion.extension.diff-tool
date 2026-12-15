import { describe, expect, it } from 'vitest';
import {
  LAYOUT_PROPERTIES,
  type LayoutField,
  type LayoutFieldPair,
  type LayoutsPair,
  escapeHtml,
  fieldLabel,
  fieldName,
  fieldRowHtml,
  layouterLabel,
  pairDiffers,
  selectableItems,
  selectionIndex,
  tableLabel,
  toMergeSelections,
  valueHtml,
} from '../src/components/documents/layout/layoutDiff';

// The pure part of the Layout diff: which rows can be selected, what a selection sends to the merge endpoint,
// and how a value is written into the diff HTML.

const field = (fieldId: string, extra: Partial<LayoutField> = {}): LayoutField => ({
  token: fieldId,
  fieldId: fieldId,
  name: null,
  renderType: null,
  linkRoles: null,
  noStructure: false,
  ...extra,
});

/** A row of a field list; `row('fieldsAtEnd/status', 'SAME', 0, 0)` has the field on both sides. */
const row = (
  key: string,
  status: LayoutFieldPair['status'],
  leftPosition: number | null,
  rightPosition: number | null,
  extra: Partial<LayoutFieldPair> = {},
): LayoutFieldPair => {
  const fieldId = key.split('/')[1].split('#')[0];
  return {
    key: key,
    leftPosition: leftPosition,
    rightPosition: rightPosition,
    leftField: leftPosition === null ? null : field(fieldId),
    rightField: rightPosition === null ? null : field(fieldId),
    status: status,
    movedGroup: null,
    modified: status === 'MODIFIED',
    ...extra,
  };
};

const pair = (extra: Partial<LayoutsPair> = {}): LayoutsPair => ({
  typeId: 'requirement',
  typeName: 'Requirement',
  leftPresent: true,
  rightPresent: true,
  label: { left: 'Requirement', right: 'Requirement', status: 'SAME' },
  layouter: { left: 'paragraph', right: 'paragraph', status: 'SAME' },
  fieldsAtEndAsTable: { left: 'false', right: 'false', status: 'SAME' },
  hidden: { left: 'false', right: 'false', status: 'SAME' },
  noPageBreak: { left: 'false', right: 'false', status: 'SAME' },
  fieldsAtStart: [],
  fieldsAtEnd: [],
  sidebarFields: [],
  ...extra,
});

describe('selectableItems', () => {
  it('offers nothing for equal layouts', () => {
    const equal = pair({
      fieldsAtStart: [row('fieldsAtStart/id', 'SAME', 0, 0)],
    });

    expect(selectableItems(equal)).toEqual([]);
    expect(pairDiffers(equal)).toBe(false);
  });

  it('offers every row which differs, in the order of the view', () => {
    const differing = pair({
      layouter: { left: 'paragraph', right: 'section', status: 'MODIFIED' },
      fieldsAtEndAsTable: { left: 'true', right: 'false', status: 'MODIFIED' },
      fieldsAtStart: [row('fieldsAtStart/id', 'SAME', 0, 0)],
      fieldsAtEnd: [row('fieldsAtEnd/status', 'REMOVED', null, 1)],
      sidebarFields: [row('sidebarWorkItemFields/status', 'ADDED', 0, null)],
    });

    expect(selectableItems(differing)).toEqual([
      { typeId: 'requirement', kind: 'layouter' },
      { typeId: 'requirement', kind: 'fieldsAtEndAsTable' },
      { typeId: 'requirement', kind: 'field', key: 'fieldsAtEnd/status' },
      { typeId: 'requirement', kind: 'field', key: 'sidebarWorkItemFields/status' },
    ]);
    expect(pairDiffers(differing)).toBe(true);
  });

  it('offers a layout of one document only as a whole', () => {
    const sourceOnly = pair({
      rightPresent: false,
      layouter: { left: 'paragraph', right: null, status: 'ADDED' },
      fieldsAtStart: [row('fieldsAtStart/id', 'ADDED', 0, null)],
    });

    expect(selectableItems(sourceOnly)).toEqual([{ typeId: 'requirement', kind: 'layout' }]);
  });

  it('offers a moved field once, though it has two rows, even between two lists', () => {
    const moved = pair({
      fieldsAtStart: [row('fieldsAtStart/id', 'MOVED', 0, null, { rightPosition: 1, movedGroup: 'fieldsAtEnd' })],
      fieldsAtEnd: [
        row('fieldsAtEnd/status', 'MOVED', 0, null, { rightPosition: 2 }),
        row('fieldsAtStart/id', 'MOVED', null, 1, { leftPosition: 0, movedGroup: 'fieldsAtStart' }),
        row('fieldsAtEnd/status', 'MOVED', null, 2, { leftPosition: 0 }),
      ],
    });

    expect(selectableItems(moved)).toEqual([
      { typeId: 'requirement', kind: 'field', key: 'fieldsAtStart/id' },
      { typeId: 'requirement', kind: 'field', key: 'fieldsAtEnd/status' },
    ]);
  });
});

describe('the layout properties', () => {
  it('offers each property which differs, in the order of the view', () => {
    const differing = pair({
      label: { left: 'Requirement', right: 'Requirements', status: 'MODIFIED' },
      hidden: { left: 'true', right: 'false', status: 'MODIFIED' },
      noPageBreak: { left: 'false', right: 'true', status: 'MODIFIED' },
    });

    expect(selectableItems(differing).map((item) => item.kind)).toEqual(['label', 'hidden', 'noPageBreak']);
  });

  it('sends a selected property as true', () => {
    const [selection] = toMergeSelections([
      { typeId: 'requirement', kind: 'label' },
      { typeId: 'requirement', kind: 'hidden' },
      { typeId: 'requirement', kind: 'noPageBreak' },
    ]);

    expect(selection).toMatchObject({
      label: true,
      layouter: false,
      fieldsAtEndAsTable: false,
      hidden: true,
      noPageBreak: true,
    });
  });

  it('shows the label, or "none" for an empty one, and the flags as yes or no', () => {
    const format = (key: string, value: string) =>
      LAYOUT_PROPERTIES.find((property) => property.key === key)!.format(value);

    expect(LAYOUT_PROPERTIES.map((property) => property.label)).toEqual([
      'Label',
      'Content',
      'Fields at end as table',
      'Hidden',
      'No page breaks',
    ]);
    expect(format('label', 'Requirement')).toBe('Requirement');
    expect(format('label', '')).toBe('none');
    expect(format('hidden', 'true')).toBe('yes');
    expect(format('noPageBreak', 'false')).toBe('no');
  });
});

describe('toMergeSelections', () => {
  it('groups the selected rows by type', () => {
    const selections = toMergeSelections([
      { typeId: 'requirement', kind: 'layouter' },
      { typeId: 'requirement', kind: 'field', key: 'fieldsAtEnd/status' },
      { typeId: 'requirement', kind: 'field', key: 'fieldsAtEnd/severity' },
      { typeId: 'task', kind: 'layout' },
      { typeId: 'requirement', kind: 'field', key: 'sidebarWorkItemFields/assignee' },
      { typeId: 'requirement', kind: 'fieldsAtEndAsTable' },
    ]);

    expect(selections).toEqual([
      {
        typeId: 'requirement',
        label: false,
        layouter: true,
        fieldsAtEndAsTable: true,
        hidden: false,
        noPageBreak: false,
        fields: ['fieldsAtEnd/status', 'fieldsAtEnd/severity', 'sidebarWorkItemFields/assignee'],
      },
      {
        typeId: 'task',
        label: false,
        layouter: false,
        fieldsAtEndAsTable: false,
        hidden: false,
        noPageBreak: false,
        fields: [],
      },
    ]);
  });

  it('sends nothing for nothing selected', () => {
    expect(toMergeSelections([])).toEqual([]);
  });
});

describe('selectionIndex', () => {
  it('tells every row of every type apart', () => {
    const indexes = new Set([
      selectionIndex({ typeId: 'requirement', kind: 'layout' }),
      selectionIndex({ typeId: 'requirement', kind: 'layouter' }),
      selectionIndex({ typeId: 'requirement', kind: 'field', key: 'fieldsAtEnd/status' }),
      selectionIndex({ typeId: 'requirement', kind: 'field', key: 'fieldsAtEnd/status#2' }),
      selectionIndex({ typeId: 'requirement', kind: 'field', key: 'sidebarWorkItemFields/status' }),
      selectionIndex({ typeId: 'task', kind: 'field', key: 'fieldsAtEnd/status' }),
    ]);

    expect(indexes.size).toBe(6);
  });
});

describe('labels', () => {
  it('names a layouter by its dialog label and its ID', () => {
    expect(layouterLabel('paragraph')).toBe('Description (paragraph)');
    expect(layouterLabel('customLayouter')).toBe('customLayouter');
    expect(layouterLabel(null)).toBe('none');
  });

  it('says whether the fields at the end are a table', () => {
    expect(tableLabel('true')).toBe('yes');
    expect(tableLabel('false')).toBe('no');
  });

  it('names a field with what it shows and how', () => {
    expect(fieldLabel(field('status'))).toBe('status');
    // A field named by its ID is not named twice
    expect(fieldLabel(field('status', { name: 'status' }))).toBe('status');
    expect(fieldLabel(field('status', { name: 'Status', renderType: 'image-text' }))).toBe(
      'Status (status), Icon and Text',
    );
    expect(fieldLabel(field('severity', { renderType: 'unknown-style' }))).toBe('severity, unknown-style');
    expect(fieldLabel(field('linkedWorkItems', { linkRoles: ['relates_to', 'depends_on'], noStructure: false }))).toBe(
      'linkedWorkItems, roles: relates_to, depends_on',
    );
    expect(fieldLabel(field('linkedWorkItems', { noStructure: true }))).toBe('linkedWorkItems, no-structure');
  });
});

describe('valueHtml', () => {
  it('writes an equal value as plain text', () => {
    expect(valueHtml('1.', 'Status', 'Status', 'SAME')).toBe('1. Status');
  });

  it('marks the source value as removed and the target value as added', () => {
    expect(valueHtml('Content:', 'A', 'B', 'MODIFIED')).toBe(
      'Content: <span class="diff-html-removed">A</span> <span class="diff-html-added">B</span>',
    );
    expect(valueHtml('2.', 'A', null, 'ADDED')).toBe('2. <span class="diff-html-removed">A</span>');
    expect(valueHtml('2.', null, 'B', 'REMOVED')).toBe('2. <span class="diff-html-added">B</span>');
  });

  it('escapes what the layout holds', () => {
    expect(valueHtml('', '<b>x</b>', '"&\'', 'MODIFIED')).toBe(
      '<span class="diff-html-removed">&lt;b&gt;x&lt;/b&gt;</span> <span class="diff-html-added">&quot;&amp;&#39;</span>',
    );
    expect(escapeHtml('a & b')).toBe('a &amp; b');
  });
});

describe('fieldRowHtml', () => {
  it('numbers each side by its own list', () => {
    expect(fieldRowHtml(row('fieldsAtEnd/status', 'SAME', 2, 0))).toEqual({
      left: '3. status',
      right: '1. status',
      unified: '3. status',
    });
  });

  it('marks a modified field as removed on the left and added on the right', () => {
    const modified = row('fieldsAtEnd/status', 'MODIFIED', 0, 0, {
      rightField: field('status', { renderType: 'image' }),
    });

    expect(fieldRowHtml(modified)).toEqual({
      left: '1. <span class="diff-html-removed">status</span>',
      right: '1. <span class="diff-html-added">status, Icon</span>',
      unified: '1. <span class="diff-html-removed">status</span> <span class="diff-html-added">status, Icon</span>',
    });
  });

  it('leaves the other side of an added or a removed field empty', () => {
    expect(fieldRowHtml(row('fieldsAtEnd/severity', 'ADDED', 1, null))).toEqual({
      left: '2. <span class="diff-html-removed">severity</span>',
      right: '',
      unified: '2. <span class="diff-html-removed">severity</span>',
    });
    // The unified view numbers the fields of the source only
    expect(fieldRowHtml(row('fieldsAtEnd/plannedIn', 'REMOVED', null, 3))).toEqual({
      left: '',
      right: '4. <span class="diff-html-added">plannedIn</span>',
      unified: '<span class="diff-html-added">plannedIn</span>',
    });
  });

  it('tells where the other document has a moved field', () => {
    expect(fieldRowHtml(row('fieldsAtEnd/severity', 'MOVED', 1, null, { rightPosition: 3 }))).toEqual({
      left: '2. severity',
      right: '<span class="layout-moved">moved to position 4</span>',
      unified: '2. severity <span class="layout-moved">moved to position 4</span>',
    });
    expect(fieldRowHtml(row('fieldsAtEnd/severity', 'MOVED', null, 3, { leftPosition: 1 }))).toEqual({
      left: '<span class="layout-moved">moved from position 2</span>',
      right: '4. severity',
      unified: 'severity <span class="layout-moved">moved from position 2</span>',
    });
  });

  it('names the other list of a field moved between lists, and marks a changed entry', () => {
    const movedFrom = row('fieldsAtStart/status', 'MOVED', 0, null, {
      rightPosition: 1,
      movedGroup: 'fieldsAtEnd',
      modified: true,
    });
    const movedTo = row('fieldsAtStart/status', 'MOVED', null, 1, {
      leftPosition: 0,
      movedGroup: 'fieldsAtStart',
      modified: true,
    });

    expect(fieldRowHtml(movedFrom).left).toBe('1. <span class="diff-html-removed">status</span>');
    expect(fieldRowHtml(movedFrom).right).toBe(
      '<span class="layout-moved">moved to position 2 in Fields at end</span>',
    );
    expect(fieldRowHtml(movedTo).left).toBe(
      '<span class="layout-moved">moved from position 1 in Fields at start</span>',
    );
    expect(fieldRowHtml(movedTo).right).toBe('2. <span class="diff-html-added">status</span>');
  });

  it('names a field by its name, else by its ID', () => {
    expect(
      fieldName(row('fieldsAtEnd/status', 'ADDED', 0, null, { leftField: field('status', { name: 'Status' }) })),
    ).toBe('Status');
    expect(fieldName(row('fieldsAtEnd/plannedIn', 'REMOVED', null, 0))).toBe('plannedIn');
  });
});
