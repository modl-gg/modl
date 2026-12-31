import test from 'node:test';
import assert from 'node:assert/strict';
import {
  CHECKBOX_VALUE_SEPARATOR,
  CHECKED_VALUE,
  NO_NAVIGATION,
  checkedNavigationTarget,
  chosenValues,
  isFieldDraftComplete,
  mappedSections,
  navigableOptions,
  newOptionProblem,
  normalizedOptions,
  optionNavigationOf,
  optionProblem,
  optionsAcceptable,
  submittedFormField,
  type FormFieldDraft,
  type FormFieldType,
} from './form-field-editing.ts';
import { selectedCheckboxValues } from './form-visibility.ts';

function draft<Type extends FormFieldType>(type: Type, overrides: Partial<FormFieldDraft<Type>> = {}): FormFieldDraft<Type> {
  return {
    id: 'field',
    type,
    label: 'Question',
    description: '',
    required: false,
    options: [],
    order: 1,
    sectionId: 'main',
    optionNavigation: {},
    ...overrides,
  };
}

await test('options are trimmed, emptied entries are dropped, and later duplicates are dropped', () => {
  assert.deepEqual(normalizedOptions([' Yes ', '', '   ', 'No', 'Yes', 'No ']), ['Yes', 'No']);
});

await test('choice options need at least one entry and checkboxes options cannot contain a comma', () => {
  assert.equal(optionsAcceptable('dropdown', []), false);
  assert.equal(optionsAcceptable('dropdown', ['Red, green']), true);
  assert.equal(optionsAcceptable('multiple_choice', ['Red, green']), true);
  assert.equal(optionsAcceptable('checkboxes', ['Red, green']), false);
  assert.equal(optionsAcceptable('checkboxes', ['Red', 'Green']), true);
});

await test('an option can be added only when it is new, not blank, and fits the field type', () => {
  assert.equal(newOptionProblem('dropdown', ['Yes'], '  '), 'newOption');
  assert.equal(newOptionProblem('dropdown', ['Yes'], ' Yes '), 'newOption');
  assert.equal(newOptionProblem('dropdown', ['Yes'], 'No'), null);
  assert.equal(newOptionProblem('checkboxes', ['Yes'], 'Maybe, later'), 'noComma');
  assert.equal(newOptionProblem('dropdown', ['Yes'], 'Maybe, later'), null);
});

await test('a choice field is complete only with a label and acceptable options', () => {
  assert.equal(isFieldDraftComplete(draft('dropdown', { options: ['Yes'] })), true);
  assert.equal(isFieldDraftComplete(draft('dropdown', { options: ['', ' '] })), false);
  assert.equal(isFieldDraftComplete(draft('checkboxes', { options: ['a,b'] })), false);
  assert.equal(isFieldDraftComplete(draft('text', { label: '  ' })), false);
  assert.equal(isFieldDraftComplete(draft('text')), true);
});

await test('a repeated option or a comma in a checkboxes option names its problem and blocks saving', () => {
  assert.equal(optionProblem('dropdown', ['Yes', ' Yes '], 0), null);
  assert.equal(optionProblem('dropdown', ['Yes', ' Yes '], 1), 'duplicateOption');
  assert.equal(optionProblem('dropdown', ['Yes', '', ' '], 2), null);
  assert.equal(optionProblem('checkboxes', ['Yes, often'], 0), 'noComma');
  assert.equal(isFieldDraftComplete(draft('dropdown', { options: ['Yes', 'Yes'] })), false);
  assert.equal(isFieldDraftComplete(draft('dropdown', { options: ['Yes', ''] })), true);
});

await test('an option cannot show the section its own field is in', () => {
  const optionNavigation = { Yes: 'main', No: 'details' };
  assert.deepEqual(submittedFormField(draft('dropdown', { options: ['Yes', 'No'], optionNavigation })).optionSectionMapping, { No: 'details' });
  assert.equal(submittedFormField(draft('checkbox', { optionNavigation: { [CHECKED_VALUE]: 'main' } })).optionSectionMapping, undefined);
});

await test('a checkboxes field keeps its options', () => {
  const field = submittedFormField(draft('checkboxes', { options: ['Rules', ' Rules', 'Discord'] }));
  assert.deepEqual(field.options, ['Rules', 'Discord']);
});

await test('switching to text drops options and navigation', () => {
  const field = submittedFormField(draft('text', { options: ['Other'], optionNavigation: { Other: 'details' } }));
  assert.equal(field.options, undefined);
  assert.equal(field.optionSectionMapping, undefined);
});

await test('a removed option drops its mapping and unset targets are left out', () => {
  const field = submittedFormField(draft('dropdown', {
    options: ['Yes'],
    optionNavigation: { Yes: 'details', Other: 'hidden', Never: NO_NAVIGATION },
  }));
  assert.deepEqual(field.optionSectionMapping, { Yes: 'details' });
});

await test('a checkbox field navigates on its checked value', () => {
  const field = submittedFormField(draft('checkbox', { optionNavigation: { [CHECKED_VALUE]: 'details', Other: 'hidden' } }));
  assert.deepEqual(field.optionSectionMapping, { [CHECKED_VALUE]: 'details' });
});

await test('a renamed option keeps its section under its final text and a duplicate keeps the first one', () => {
  const options = [{ value: ' Yes! ', section: 'details' }, { value: 'No', section: NO_NAVIGATION }, { value: 'Yes!', section: 'other' }];
  const field = submittedFormField(draft('dropdown', {
    options: options.map((option) => option.value),
    optionNavigation: optionNavigationOf('dropdown', options, ''),
  }));
  assert.deepEqual(field.options, ['Yes!', 'No']);
  assert.deepEqual(field.optionSectionMapping, { 'Yes!': 'details' });
  assert.deepEqual(navigableOptions(options).map((option) => option.section), ['details', NO_NAVIGATION]);
});

await test('a checkbox navigation target is read from the checked value or the legacy one', () => {
  assert.deepEqual(optionNavigationOf('checkbox', [{ value: 'Yes', section: 'hidden' }], 'details'), { [CHECKED_VALUE]: 'details' });
  assert.equal(checkedNavigationTarget({ [CHECKED_VALUE]: 'details' }), 'details');
  assert.equal(checkedNavigationTarget({ checked: 'legacy' }), 'legacy');
  assert.equal(checkedNavigationTarget(undefined), '');
});

await test('mapped sections come only from choice and checkbox fields', () => {
  const mapping = { Other: 'details', [CHECKED_VALUE]: 'checked-section' };
  assert.deepEqual(mappedSections({ type: 'text', optionSectionMapping: mapping }, ['Other']), []);
  assert.deepEqual(mappedSections({ type: 'textarea', optionSectionMapping: mapping }, ['Other']), []);
  assert.deepEqual(mappedSections({ type: 'file_upload', optionSectionMapping: mapping }, ['Other']), []);
  assert.deepEqual(mappedSections({ type: 'dropdown', optionSectionMapping: mapping }, ['Other']), ['details']);
  assert.deepEqual(mappedSections({ type: 'checkboxes', optionSectionMapping: mapping }, ['Other', 'None']), ['details']);
  assert.deepEqual(mappedSections({ type: 'checkbox', optionSectionMapping: mapping }, [CHECKED_VALUE]), ['checked-section']);
  assert.deepEqual(mappedSections({ type: 'checkbox', optionSectionMapping: { checked: 'legacy' } }, [CHECKED_VALUE]), ['legacy']);
  assert.deepEqual(mappedSections({ type: 'dropdown' }, ['Other']), []);
});

await test('chosen values read strings, ticked checkboxes, and option lists', () => {
  assert.deepEqual(chosenValues('Other'), ['Other']);
  assert.deepEqual(chosenValues(''), []);
  assert.deepEqual(chosenValues(true), [CHECKED_VALUE]);
  assert.deepEqual(chosenValues(false), []);
  assert.deepEqual(chosenValues(['Rules', { url: 'file' }]), ['Rules']);
  assert.deepEqual(chosenValues(undefined), []);
});

await test('a checkbox option that contains the answer separator is refused because answers are split on it', () => {
  const option = `Chat${CHECKBOX_VALUE_SEPARATOR}Combat`;

  assert.equal(optionsAcceptable('checkboxes', [option]), false);
  assert.deepEqual(selectedCheckboxValues(option), ['Chat', 'Combat']);
});
