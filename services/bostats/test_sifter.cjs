const assert = require('node:assert/strict');
const { checkSection, locales } = require('./report_section.cjs');
const context = checkSection('create_sifter');
for (const locale of locales) {
  const entry = context.labels[locale];
  assert.equal(Object.keys(entry.labels).length, 4);
  assert.equal(context.translations[locale].sections.create_sifter, entry.title);
  assert.equal(context.translations[locale].descriptions.create_sifter, entry.description);
  assert.equal(context.translations[locale].stages.source_sync, entry.stage);
  assert.ok(context.translations[locale].units.calls);
  assert.ok(context.translations[locale].units.transactions);
  assert.match(entry.description, /不是流量字节|not bytes|não são bytes/);
}
console.log('Sifter report localization passed (three languages, source-call units and period).');
