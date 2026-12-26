const assert = require('node:assert/strict');
const { checkSection, locales } = require('./report_section.cjs');
const context = checkSection('lightmanscurrency');
for (const locale of locales) {
  const entry = context.labels[locale];
  assert.deepEqual(Object.keys(entry.labels).sort(), ['flushed_calls', 'requested_calls', 'saved_calls']);
  assert.equal(context.translations[locale].sections.lightmanscurrency, entry.title);
  assert.equal(context.translations[locale].descriptions.lightmanscurrency, entry.description);
  assert.match(entry.description, /不是流量节省|not measured traffic savings|não são economia medida/);
}
console.log('Currency bank sync localization PASS (three languages, calls and period).');
