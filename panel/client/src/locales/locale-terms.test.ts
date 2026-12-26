import test from 'node:test';
import assert from 'node:assert/strict';
import { readLocale } from '../../../test-support/locale-files.ts';

interface RejectedTerm {
  readonly locale: string;
  readonly rejected: RegExp;
  readonly chosen: string;
  readonly except?: readonly string[];
}

const S3_KEYS = ['settings.storage.s3'];

const REJECTED_TERMS: readonly RejectedTerm[] = [
  { locale: 'fr', rejected: /clés? d['’]accès/iu, chosen: 'passkey', except: S3_KEYS },
  { locale: 'fr', rejected: /(?<!\p{L})panneaux?(?!\p{L})/iu, chosen: 'panel' },
  { locale: 'fr', rejected: /rediffusion/iu, chosen: 'replay' },
  { locale: 'fr', rejected: /(?<!\p{L})(?:tu|ton|ta|tes|toi)(?!\p{L})/iu, chosen: 'vous' },
  { locale: 'fr', rejected: /(?<!\p{L})(?:Attends|Mets|Saisis|Vérifie|Essaie|Réessaie|Choisis)(?!\p{L})/u, chosen: 'vous' },
  { locale: 'es', rejected: /llaves? de acceso/iu, chosen: 'passkey' },
  { locale: 'es', rejected: /claves? de acceso/iu, chosen: 'passkey', except: S3_KEYS },
  { locale: 'es', rejected: /evidencia/iu, chosen: 'pruebas' },
  { locale: 'de', rejected: /Inhaber|Eigentümer/iu, chosen: 'Besitzer' },
  { locale: 'de', rejected: /Berufung|Beschwerde/iu, chosen: 'Einspruch' },
  { locale: 'de', rejected: /Wiederholung/u, chosen: 'Replay', except: ['settings.live.'] },
  { locale: 'de', rejected: /(?<!\p{L})Bericht/u, chosen: 'Meldung', except: ['settings.status.', 'pages.setup.import.'] },
  { locale: 'it', rejected: /(?<!\p{L})ricors[oi](?!\p{L})/iu, chosen: 'appello' },
  { locale: 'it', rejected: /(?<!\p{L})(?:grazi(?:a|at|are)|perdon)/iu, chosen: 'revocare' },
  { locale: 'it', rejected: /(?<!\p{L})sanzion/iu, chosen: 'punizione' },
  { locale: 'nl', rejected: /bezwaar/iu, chosen: 'beroep' },
  { locale: 'nl', rejected: /(?<!\p{L})gratie/iu, chosen: 'kwijtschelden' },
  { locale: 'nl', rejected: /paneel|panelen/iu, chosen: 'panel' },
  { locale: 'ja', rejected: /異議(?!申し立て)|アピール/u, chosen: '異議申し立て' },
  { locale: 'ja', rejected: /役割/u, chosen: 'ロール' },
  { locale: 'ja', rejected: /所有者/u, chosen: 'オーナー' },
  { locale: 'ja', rejected: /恩赦|赦免/u, chosen: '解除' },
  { locale: 'ja', rejected: /重要度|深刻度/u, chosen: '重大度' },
  { locale: 'hi', rejected: /दंड|दण्ड|सजा/u, chosen: 'सज़ा' },
  { locale: 'hi', rejected: /ज्ञानको[शष]|नॉलेज बेस/u, chosen: 'नॉलेजबेस' },
  { locale: 'hi', rejected: /त्वचा/u, chosen: 'स्किन' },
  { locale: 'zh', rejected: /惩罚/u, chosen: '处罚' },
  { locale: 'zh', rejected: /员工/u, chosen: '工作人员' },
  { locale: 'zh', rejected: /赦免/u, chosen: '撤销' },
  { locale: 'zh', rejected: /您/u, chosen: '你' },
  { locale: 'ru', rejected: /помилова|амнист/iu, chosen: 'снять' },
  { locale: 'ru', rejected: /реплей|реплее/iu, chosen: 'повтор' },
  { locale: 'ru', rejected: /репорт/iu, chosen: 'жалоба', except: ['tickets.bugReport'] },
  { locale: 'pt', rejected: /recurso/iu, chosen: 'apelação', except: ['pages.setup.finish.docs'] },
  { locale: 'pt', rejected: /marcador/iu, chosen: 'etiqueta', except: ['markdown.'] },
  { locale: 'pt', rejected: /(?<!\p{L})mutad[oa]/iu, chosen: 'silenciado' },
];

await test('every locale uses one word for each concept', () => {
  for (const { locale, rejected, chosen, except = [] } of REJECTED_TERMS) {
    const offending = Array.from(readLocale(locale))
      .filter(([key, text]) => rejected.test(text) && !except.some((prefix) => key.startsWith(prefix)))
      .map(([key]) => key);
    assert.deepEqual(offending, [], `${locale} says "${chosen}" where these texts match ${String(rejected)}`);
  }
});
