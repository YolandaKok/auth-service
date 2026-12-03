import { ThemeProvider } from '@mui/material/styles';
import { act, render, screen } from '@testing-library/react';
import { Provider } from 'react-redux';
import { RouterProvider } from 'react-router-dom';
import { makeStore } from '../../src/app/store';
import { router } from '../../src/routes/router';
import { theme } from '../../src/theme/theme';

vi.mock('../../src/features/auth/authClient', () => ({
  getAccessToken: vi.fn(async () => 'test-access-token'),
  currentUserName: vi.fn(() => 'Dana'),
  signOut: vi.fn(),
}));

describe('router', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(JSON.stringify({ tenantId: 't', tenantName: 'Acme', subject: 's', tenantAdmin: true }), {
          status: 200,
          headers: { 'content-type': 'application/json' },
        }),
      ),
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('opens each page lazily with its title', async () => {
    render(
      <ThemeProvider theme={theme}>
        <Provider store={makeStore()}>
          <RouterProvider router={router} />
        </Provider>
      </ThemeProvider>,
    );

    expect(await screen.findByText('Teams will appear here.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Teams' })).toBeInTheDocument();

    for (const [path, title, text] of [
      ['/users', 'Users', 'Users will appear here.'],
      ['/roles', 'Roles and hierarchy', 'Roles and the hierarchy will appear here.'],
      ['/invitations', 'Invitations', 'Invitations will appear here.'],
    ]) {
      await act(() => router.navigate(path));

      expect(await screen.findByText(text)).toBeInTheDocument();
      expect(screen.getByRole('heading', { level: 1, name: title })).toBeInTheDocument();
    }
  });
});
