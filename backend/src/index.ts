import { runScheduledMaintenance } from './jobs/cleanup_retry';
import { handleDeleteDeviceMe, handlePatchDeviceMe } from './routes/devices';
import { handleGetFile } from './routes/files';
import { handleHealth } from './routes/health';
import {
  handleGetMessage,
  handleListMessages,
  handlePostMessageEvent,
} from './routes/messages';
import { handleCreatePairingCode, handlePairDevice } from './routes/pairing';
import { handleSend } from './routes/send';
import {
  handleCreateToken,
  handleDeleteToken,
  handleListTokens,
  handlePatchToken,
} from './routes/tokens';
import { PushBridgeStore } from './storage/repositories';
import { ApiHttpError, Env, errorResponse } from './types';

export function createFetchHandler(fetchFn: typeof fetch = fetch) {
  return async (request: Request, env: Env): Promise<Response> => {
    const requestId = crypto.randomUUID();
    try {
      const url = new URL(request.url);
      const path = url.pathname;
      const method = request.method.toUpperCase();
      const store = new PushBridgeStore(env.DB);

      if (method === 'GET' && path === '/health') {
        return handleHealth();
      }

      if (method === 'POST' && path === '/v1/admin/pairing-codes') {
        return await handleCreatePairingCode(request, env, store);
      }

      if (method === 'POST' && path === '/v1/pair') {
        return await handlePairDevice(request, env, store);
      }

      if (path === '/v1/devices/me') {
        if (method === 'PATCH') return await handlePatchDeviceMe(request, env, store);
        if (method === 'DELETE') return await handleDeleteDeviceMe(request, env, store);
      }

      if (path === '/v1/tokens') {
        if (method === 'GET') return await handleListTokens(request, env, store);
        if (method === 'POST') return await handleCreateToken(request, env, store);
      }

      const tokenMatch = /^\/v1\/tokens\/([^/]+)$/.exec(path);
      if (tokenMatch) {
        const tokenId = decodeURIComponent(tokenMatch[1]!);
        if (method === 'PATCH') return await handlePatchToken(request, env, store, tokenId);
        if (method === 'DELETE') return await handleDeleteToken(request, env, store, tokenId);
      }

      if (path === '/v1/send' && (method === 'GET' || method === 'POST')) {
        return await handleSend({ request, url, env, store, fetchFn });
      }

      if (method === 'GET' && path === '/v1/messages') {
        return await handleListMessages(request, url, env, store);
      }

      const msgEventsMatch = /^\/v1\/messages\/([^/]+)\/events$/.exec(path);
      if (msgEventsMatch && method === 'POST') {
        const messageId = decodeURIComponent(msgEventsMatch[1]!);
        return await handlePostMessageEvent(request, env, store, messageId);
      }

      const msgMatch = /^\/v1\/messages\/([^/]+)$/.exec(path);
      if (msgMatch && method === 'GET') {
        const messageId = decodeURIComponent(msgMatch[1]!);
        return await handleGetMessage(request, env, store, messageId);
      }

      const fileMatch = /^\/v1\/files\/([^/]+)$/.exec(path);
      if (fileMatch && method === 'GET') {
        const fileId = decodeURIComponent(fileMatch[1]!);
        return await handleGetFile(request, url, env, store, fileId);
      }

      throw new ApiHttpError(404, 'NOT_FOUND', 'Route not found');
    } catch (err) {
      return errorResponse(err instanceof Error ? err : new Error('Unknown error'), requestId);
    }
  };
}

const worker: ExportedHandler<Env> = {
  fetch: createFetchHandler(),
  async scheduled(_controller: ScheduledController, env: Env): Promise<void> {
    await runScheduledMaintenance(env);
  },
};

export default worker;
