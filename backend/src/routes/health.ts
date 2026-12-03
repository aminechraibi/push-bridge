import { jsonResponse } from '../types';

export function handleHealth(): Response {
  return jsonResponse({ ok: true, version: '1' }, 200);
}
