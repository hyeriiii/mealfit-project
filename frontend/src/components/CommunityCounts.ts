import { createContext, useContext } from 'react';
import type { CommunityStats } from '../api/community';

export const CommunityCounts = createContext<Record<string, CommunityStats>>({});
export function useCounts() {
  return useContext(CommunityCounts);
}
