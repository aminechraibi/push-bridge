import { requireManagementAuth } from '../auth/middleware';
import { PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env, jsonResponse, ReceiptEventType } from '../types';
import { isValidIsoUtc, parseJsonBody } from '../validation/schemas';

const ALLOWED_EVENTS = new Set<ReceiptEventType>(['received', 'opened', 'acknowledged']);

export async function handleListMessages(
  request: Request,
  url: URL,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const limitParam = url.searchParams.get('limit');
  const limit = limitParam ? Number(limitParam) : 50;
  if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
    throw new ApiHttpError(400, 'INVALID_LIMIT', "'limit' must be an integer between 1 and 100");
  }
  const cursor = url.searchParams.get('cursor');
  const page = await store.listMessagePages({ deviceId: device.id, limit, cursor });
  return jsonResponse(page, 200);
}

export async function handleGetMessage(
  request: Request,
  env: Env,
  store: PushBridgeStore,
  messageId: string,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const record = await store.getMessageRecord(messageId, device.id);
  if (!record) {
    throw new ApiHttpError(404, 'MESSAGE_NOT_FOUND', 'Message not found');
  }
  return jsonResponse(record, 200);
}

export async function handlePostMessageEvent(
  request: Request,
  env: Env,
  store: PushBridgeStore,
  messageId: string,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const body = await parseJsonBody(request, 2048);

  for (const key of Object.keys(body)) {
    if (!['event', 'event_id', 'at'].includes(key)) {
      throw new ApiHttpError(400, 'UNKNOWN_FIELD', `Unknown field '${key}'`);
    }
  }

  const event = body.event as ReceiptEventType;
  const eventId = typeof body.event_id === 'string' ? body.event_id.trim() : '';
  const at = body.at;

  if (!ALLOWED_EVENTS.has(event)) {
    throw new ApiHttpError(400, 'INVALID_EVENT', "'event' must be received, opened, or acknowledged");
  }
  if (!eventId || eventId.length > 128) {
    throw new ApiHttpError(400, 'INVALID_EVENT_ID', "'event_id' is required");
  }
  if (!isValidIsoUtc(at)) {
    throw new ApiHttpError(400, 'INVALID_TIMESTAMP', "'at' must be ISO 8601 UTC");
  }

  const recorded = await store.recordMessageEvent({
    deviceId: device.id,
    messageId,
    eventId,
    eventType: event,
    occurredAt: at,
    nowIso: new Date().toISOString(),
  });

  if (!recorded) {
    throw new ApiHttpError(404, 'MESSAGE_NOT_FOUND', 'Message not found');
  }
  return jsonResponse({ ok: true }, 200);
}
