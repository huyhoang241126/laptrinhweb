export const API_URL: string = (import.meta.env.VITE_API_URL as string | undefined) ?? 'http://localhost:8900/api';
export const USE_MOCKS: boolean =
  import.meta.env.VITE_USE_MOCKS === 'true' || import.meta.env.VITE_USE_MOCK === 'true';
export const BRANCH_ID = 1;
