import { create } from 'zustand';
import { BRANCH_ID } from '@/lib/config';

const STORAGE_KEY = 'moc-branch-id';

function readInitialBranchId(): number {
  try {
    if (typeof window !== 'undefined' && window.localStorage) {
      const raw = window.localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed = Number.parseInt(raw, 10);
        if (Number.isInteger(parsed) && parsed > 0) return parsed;
      }
    }
  } catch {
    // Ignore storage access errors (private mode / restricted environment)
  }
  return BRANCH_ID;
}

interface BranchState {
  branchId: number;
  setBranchId: (id: number) => void;
}

export const useBranchStore = create<BranchState>()((set) => ({
  branchId: readInitialBranchId(),
  setBranchId: (id) => {
    const validId = Number.isInteger(id) && id > 0 ? id : BRANCH_ID;
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        window.localStorage.setItem(STORAGE_KEY, String(validId));
      }
    } catch {
      // Ignore storage write errors
    }
    set({ branchId: validId });
  },
}));
