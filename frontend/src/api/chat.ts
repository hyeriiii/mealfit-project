export interface ChatAccount { id: number; displayName: string }
export interface ChatSession { token: string; account: ChatAccount }
export interface ChatMessage { id: number; authorId: number; displayName: string; text: string; sentAt: number }

export const chatSessionKey = 'mealfit-chat-token';
export function readChatToken() {
  try { return sessionStorage.getItem(chatSessionKey); }
  catch { return null; }
}

export class ChatError extends Error {
  constructor(public status: number) {
    super('Chat request failed');
  }
}

export async function chatRequest<T>(path: string, options: RequestInit = {}, token?: string): Promise<T> {
  const headers = new Headers();
  if (options.body) headers.set('Content-Type', 'application/json');
  if (token) headers.set('Authorization', 'Bearer ' + token);
  const timeout = AbortSignal.timeout(8000);
  const response = await fetch('/api/mealfit' + path, {
    ...options, headers, cache: 'no-store',
    signal: options.signal ? AbortSignal.any([options.signal, timeout]) : timeout,
  });
  if (!response.ok) throw new ChatError(response.status);
  return response.status === 204 ? undefined as T : response.json();
}
