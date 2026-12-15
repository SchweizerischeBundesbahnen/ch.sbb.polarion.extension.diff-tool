import { describe, expect, it } from 'vitest';
import {
  LAYOUT_PROPERTIES,
  type LayoutField,
  type LayoutsPair,
  escapeHtml,
  fieldLabel,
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
      fieldsAtStart: [{ position: 0, leftField: field('id'), rightField: field('id'), status: 'SAME' }],
    });

    expect(selectableItems(equal)).toEqual([]);
    expect(pairDiffers(equal)).toBe(false);
  });

  it('offers every row which differs, in the order of the view', () => {
    const differing = pair({
      layouter: { left: 'paragraph', right: 'section', status: 'MODIFIED' },
      fieldsAtEndAsTable: { left: 'true', right: 'false', status: 'MODIFIED' },
      fieldsAtStart: [{ position: 0, leftField: field('id'), rightField: field('id'), status: 'SAME' }],
      fieldsAtEnd: [{ position: 1, leftField: null, rightField: field('status'), status: 'REMOVED' }],
      sidebarFields: [{ position: 0, leftField: field('status'), rightField: null, status: 'ADDED' }],
    });

    expect(selectableItems(differing)).toEqual([
      { typeId: 'requirement', kind: 'layouter' },
      { typeId: 'requirement', kind: 'fieldsAtEndAsTable' },
      { typeId: 'requirement', kind: 'fieldsAtEnd', position: 1 },
      { typeId: 'requirement', kind: 'sidebarFields', position: 0 },
    ]);
    expect(pairDiffers(differing)).toBe(true);
  });

  it('offers a layout of one document only as a whole', () => {
    const sourceOnly = pair({
      rightPresent: false,
      layouter: { left: 'paragraph', right: null, status: 'ADDED' },
      fieldsAtStart: [{ position: 0, leftField: field('id'), rightField: null, status: 'ADDED' }],
    });

    expect(selectableItems(sourceOnly)).toEqual([{ typeId: 'requirement', kind: 'layout' }]);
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
      { typeId: 'requirement', kind: 'fieldsAtEnd', position: 3 },
      { typeId: 'requirement', kind: 'fieldsAtEnd', position: 1 },
      { typeId: 'task', kind: 'layout' },
      { typeId: 'requirement', kind: 'sidebarFields', position: 0 },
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
        fieldsAtStart: [],
        fieldsAtEnd: [3, 1],
        sidebarFields: [0],
      },
      {
        typeId: 'task',
        label: false,
        layouter: false,
        fieldsAtEndAsTable: false,
        hidden: false,
        noPageBreak: false,
        fieldsAtStart: [],
        fieldsAtEnd: [],
        sidebarFields: [],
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
      selectionIndex({ typeId: 'requirement', kind: 'fieldsAtEnd', position: 0 }),
      selectionIndex({ typeId: 'requirement', kind: 'fieldsAtEnd', position: 1 }),
      selectionIndex({ typeId: 'requirement', kind: 'sidebarFields', position: 0 }),
      selectionIndex({ typeId: 'task', kind: 'fieldsAtEnd', position: 0 }),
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
