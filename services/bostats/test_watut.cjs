const assert = require('node:assert/strict');
const { checkSection, locales } = require('./report_section.cjs');
const context = checkSection('watut');
for (const locale of locales) {
  const labels = context.labels[locale];
  assert.equal(Object.keys(labels.labels).length, 19);
  assert.equal(context.translations[locale].sections.watut, labels.title);
  assert.equal(context.translations[locale].descriptions.watut, labels.description);
  assert.equal(context.translations[locale].stages.watut_image_payload, labels.payload);
  assert.match(labels.description, /NBT/);
  for (const label of Object.values(labels.labels)) assert.ok(label.length > 0);
}
assert.notEqual(context.labels['zh-CN'].labels.server_saved_payload_bytes, context.labels['en-US'].labels.server_saved_payload_bytes);
assert.notEqual(context.labels['pt-BR'].labels.server_saved_payload_bytes, context.labels['en-US'].labels.server_saved_payload_bytes);
console.log('WATUT report labels regression passed (three languages, units and section registration).');
