const assert = require('node:assert/strict');
const { checkSection, locales } = require('./report_section.cjs');
const context = checkSection('tab_list');
for (const locale of locales) {
  const entry = context.labels[locale];
  assert.equal(Object.keys(entry.labels).length, 5);
  assert.equal(context.translations[locale].sections.tab_list, entry.title);
  assert.equal(context.translations[locale].descriptions.tab_list, entry.description);
  assert.match(entry.description, /五秒|five seconds|cinco segundos/);
  assert.match(entry.description, /不是线路节省|not wire savings|não economia na rede/);
  for (const text of Object.values(entry.labels)) assert.ok(text.length > 0);
}
console.log('TAB report localization passed (three languages, metrics and period).');
