import { chatRequest, readChatToken } from './chat';

export const loungeCategories = [
  ['review', '메뉴 후기'], ['info', '학식 정보'], ['talk', '자유 TALK'],
] as const;
export type LoungeCategory = (typeof loungeCategories)[number][0];
export interface LoungeDraft { category: LoungeCategory; title: string; body: string }
export interface LoungePost extends LoungeDraft {
  id: number; nickname: string; createdAt: number; likes: number; comments: number; liked: boolean; mine: boolean;
}
export interface LoungeDetail {
  post: LoungePost;
  comments: { id: number; body: string; createdAt: number; mine: boolean; author: boolean }[];
}
export interface LoungeFeed { posts: LoungePost[]; nextBefore: number | null }

export function loungeRequest<T>(suffix = '', options?: RequestInit) {
  return chatRequest<T>('/lounge/posts' + suffix, options, readChatToken() ?? undefined);
}
