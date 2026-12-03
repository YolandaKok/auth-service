import { ThemeProvider } from '@mui/material/styles';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { RouterProvider, createMemoryRouter } from 'react-router-dom';
import { makeStore } from '../../src/app/store';
import { theme } from '../../src/theme/theme';
import { MainLayout } from '../../src/layouts/MainLayout';

const auth = vi.hoisted(() => ({
  getAccessToken: vi.fn(async () => 'test-access-token'),
  currentUserName: vi.fn(() => 'Dana'),
  signOut: vi.fn(),
}));
vi.mock('../../src/features/auth/authClient', () => auth);

const me = { tenantId: 'tenant-1', tenantName: 'Acme', subject: 'user-1', tenantAdmin: true };

function respond(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json' },
  });
}

function renderShell(path = '/') {
  const router = createMemoryRouter(
    [
      {
        path: '/',
        element: <MainLayout />,
        children: [
          { index: true, handle: { title: 'Teams' }, element: <p>teams page</p> },
          { path: 'users', handle: { title: 'Users' }, element: <p>users page</p> },
        ],
      },
    ],
    { initialEntries: [path] },
  );
  render(
    <ThemeProvider theme={theme}>
      <Provider store={makeStore()}>
        <RouterProvider router={router} />
      </Provider>
    </ThemeProvider>,
  );
}

describe('MainLayout', () => {
  const fetchMock = vi.fn<(request: Request) => Promise<Response>>();

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
    auth.signOut.mockClear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows the sidebar, the page title and "Name · Tenant Admin" for a Tenant Admin', async () => {
    fetchMock.mockResolvedValue(respond(200, me));
    renderShell();

    expect(await screen.findByText('teams page')).toBeInTheDocument();
    const nav = screen.getByRole('navigation', { name: 'Main' });
    for (const label of ['Teams', 'Users', 'Roles and hierarchy', 'Invitations']) {
      expect(within(nav).getByRole('link', { name: label })).toBeInTheDocument();
    }
    expect(within(nav).getByText('Acme')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Teams' })).toBeInTheDocument();
    expect(screen.getByTestId('signed-in-user')).toHaveTextContent('Dana · Tenant Admin');
  });

  it('marks the current page in the sidebar and changes the title', async () => {
    fetchMock.mockResolvedValue(respond(200, me));
    renderShell('/users');

    expect(await screen.findByText('users page')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Users' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Users' })).toHaveAttribute('aria-current', 'page');
  });

  it('shows "Name · Member" for a user who is not a Tenant Admin', async () => {
    fetchMock.mockResolvedValue(respond(200, { ...me, tenantAdmin: false }));
    renderShell();

    expect(await screen.findByText('teams page')).toBeInTheDocument();
    expect(screen.getByTestId('signed-in-user')).toHaveTextContent('Dana · Member');
  });

  it('shows skeletons while the account loads, not a full-page spinner', async () => {
    fetchMock.mockReturnValue(new Promise(() => {}));
    renderShell();

    expect(await screen.findByTestId('page-skeleton')).toBeInTheDocument();
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument();
  });

  it('calls /api/me with the bearer token and no tenant or user id', async () => {
    fetchMock.mockResolvedValue(respond(200, me));
    renderShell();
    await screen.findByText('teams page');

    const request = fetchMock.mock.calls[0][0];
    expect(new URL(request.url).pathname).toBe('/api/me');
    expect(new URL(request.url).search).toBe('');
    expect(request.headers.get('Authorization')).toBe('Bearer test-access-token');
    expect(request.headers.get('X-Tenant-Id')).toBeNull();
  });

  it('shows an error with Retry and Sign out when the account is denied, and retry loads it', async () => {
    fetchMock.mockResolvedValueOnce(respond(403, { status: 403 })).mockResolvedValue(respond(200, me));
    renderShell();

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Your account could not be loaded.');
    expect(screen.queryByText('teams page')).not.toBeInTheDocument();
    expect(within(alert).getByRole('button', { name: 'Sign out' })).toBeInTheDocument();

    await userEvent.click(within(alert).getByRole('button', { name: 'Retry' }));

    expect(await screen.findByText('teams page')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('sends no Authorization header when there is no token', async () => {
    auth.getAccessToken.mockResolvedValueOnce(undefined as unknown as string);
    fetchMock.mockResolvedValue(respond(200, me));
    renderShell();
    await screen.findByText('teams page');

    expect(fetchMock.mock.calls[0][0].headers.get('Authorization')).toBeNull();
  });

  it('signs out from the top bar', async () => {
    fetchMock.mockResolvedValue(respond(200, me));
    renderShell();
    await screen.findByText('teams page');

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));

    expect(auth.signOut).toHaveBeenCalledOnce();
  });
});
