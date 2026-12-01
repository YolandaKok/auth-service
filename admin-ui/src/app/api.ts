import { createApi, fetchBaseQuery } from '@reduxjs/toolkit/query/react';
import { getAccessToken } from '../features/auth/authClient';

/**
 * The only way the UI talks to the API. Every request carries the user's access token and nothing that selects a
 * tenant or a user: the server takes the tenant from the token (AD-1, AD-15).
 */
export const api = createApi({
  reducerPath: 'api',
  baseQuery: fetchBaseQuery({
    // Same origin as the page: nginx (Compose) or the Vite dev server proxies /api to authz-service.
    baseUrl: `${window.location.origin}/api`,
    prepareHeaders: async (headers) => {
      const token = await getAccessToken();
      if (token) {
        headers.set('Authorization', `Bearer ${token}`);
      }
      return headers;
    },
  }),
  endpoints: () => ({}),
});
