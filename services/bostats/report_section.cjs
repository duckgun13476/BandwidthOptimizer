const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, 'static/app.js'), 'utf8');
const locales = ['zh-CN', 'en-US', 'pt-BR'];

function checkSection(id) {
  const context = vm.createContext({
    id, reportBundle: { generatedAtMillis: 2000 },
    escapeText: String, formatDateTime: value => 'time-' + value
  });
  const labels = vm.runInContext(source.slice(0, source.indexOf('const languageNode =')) +
    '\nconst t = key => translations[language][key];\n' +
    source.slice(source.indexOf('function detailSection('), source.indexOf('function renderTransportDetails(')) +
    source.slice(source.indexOf('function metricLabel('), source.indexOf('function metricValue(')) +
    '\n({ translations, labels: sectionLabels[id] })', context);
  for (const language of locales) {
    context.language = language;
    for (const [key, label] of Object.entries(labels.labels[language].labels)) {
      assert.equal(context.metricLabel({ sectionId: id, id: key }), label);
    }
    const html = context.detailSection({ id, metrics: [{ id: 'counters_started_at_millis', value: 1000 }] }, '');
    assert.match(html, /time-1000.*time-2000/);
  }
  return labels;
}

module.exports = { checkSection, locales };
