import { api } from '../../app/api';

/** What GET /api/me returns: the caller and tenant, resolved by the server from the token only. */
export interface Me {
  tenantId: string;
  tenantName: string;
  subject: string;
  tenantAdmin: boolean;
}

export const meApi = api.injectEndpoints({
  endpoints: (build) => ({
    getMe: build.query<Me, void>({ query: () => 'me' }),
  }),
});

export const { useGetMeQuery } = meApi;
