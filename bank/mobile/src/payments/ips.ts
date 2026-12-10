import copy from '../content/sr.json';
import { ServiceError } from '../services/errors';

const tags = new Set(['K', 'V', 'C', 'R', 'N', 'I', 'P', 'SF', 'S', 'RO', 'RL']);
const textCharacters = /^[A-Za-zČĆŽŠĐčćžšđ0-9 \n!"#$%&'()*+,./:;<=>?@\[\]^_`{}~‘’“”„-]+$/;

function invalid(): never { throw new ServiceError('INVALID_QR', copy.errors.invalidQr); }

function mod97(digits: string): number {
  let remainder = 0;
  for (const digit of digits) remainder = (remainder * 10 + Number(digit)) % 97;
  return remainder;
}

function checkText(value: string | undefined, max: number, lines: number) {
  if (!value?.trim() || value.length > max || !textCharacters.test(value) || value.split('\n').length > lines) invalid();
}

export function validateIpsQr(payload: string): Readonly<Record<string, string>> {
  let bytes = 0;
  for (const character of payload) {
    const point = character.codePointAt(0)!;
    bytes += point < 0x80 ? 1 : point < 0x800 ? 2 : point < 0x10000 ? 3 : 4;
  }
  if (bytes > 331 || payload !== payload.trim() || !payload.startsWith('K:PR|V:01|C:1|')) invalid();
  const fields: Record<string, string> = Object.create(null);
  for (const part of payload.split('|')) {
    const colon = part.indexOf(':');
    if (colon < 1 || colon === part.length - 1) invalid();
    const tag = part.slice(0, colon);
    if (!tags.has(tag) || Object.hasOwn(fields, tag)) invalid();
    fields[tag] = part.slice(colon + 1);
  }
  if (!/^[0-9]{18}$/.test(fields.R ?? '') || mod97(fields.R) !== 1) invalid();
  checkText(fields.N, 70, 3);
  if (!fields.I || fields.I.length > 18 || !/^RSD[0-9]+,[0-9]{0,2}$/.test(fields.I)
    || !/[1-9]/.test(fields.I.slice(3)) || fields.I.slice(3).split(',')[0].replace(/^0+/, '').length > 12) invalid();
  if (!/^[12][0-9]{2}$/.test(fields.SF ?? '')) invalid();
  if (fields.P !== undefined) checkText(fields.P, 70, 3);
  if (fields.S !== undefined) checkText(fields.S, 35, 1);
  if (fields.RO !== undefined && fields.RL !== undefined) invalid();
  if (fields.RO !== undefined) {
    if (fields.RO.length > 25 || !/^[0-9]{2}[A-Za-z0-9-]+$/.test(fields.RO)) invalid();
    if (fields.RO.startsWith('97') && (!/^[0-9]{2}[A-Z0-9]+$/.test(fields.RO.slice(2))
      || mod97(fields.RO.slice(4).replace(/[A-Z]/g, (letter) => String(letter.charCodeAt(0) - 55)) + fields.RO.slice(2, 4)) !== 1)) invalid();
  }
  if (fields.RL !== undefined && (fields.RL.length > 140 || !/^[A-Za-z0-9]+$/.test(fields.RL))) invalid();
  return fields;
}
