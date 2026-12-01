import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import List from '@mui/material/List';
import ListItemButton from '@mui/material/ListItemButton';
import ListItemText from '@mui/material/ListItemText';
import Skeleton from '@mui/material/Skeleton';
import Typography from '@mui/material/Typography';
import { NavLink, Outlet, useMatches } from 'react-router-dom';
import { ErrorAlert } from '../components/ErrorAlert';
import { PageSkeleton } from '../components/PageSkeleton';
import { currentUserName, signOut } from '../features/auth/authClient';
import { useGetMeQuery } from '../features/me/meApi';
import { layout } from '../theme/theme';

export const NAVIGATION = [
  { to: '/', label: 'Teams' },
  { to: '/users', label: 'Users' },
  { to: '/roles', label: 'Roles and hierarchy' },
  { to: '/invitations', label: 'Invitations' },
];

export interface RouteHandle {
  title: string;
}

/** The shell: fixed sidebar, top bar with the page title and the signed-in user, and the page below. */
export function MainLayout() {
  const { data: me, isLoading, isError, refetch } = useGetMeQuery();
  const matches = useMatches();
  const title = (matches.at(-1)?.handle as RouteHandle | undefined)?.title ?? '';
  const name = currentUserName();
  const role = me?.tenantAdmin ? 'Tenant Admin' : 'Member';

  return (
    <Box sx={{ display: 'flex', minHeight: '100vh' }}>
      <Box
        component="nav"
        aria-label="Main"
        sx={{
          position: 'fixed',
          top: 0,
          bottom: 0,
          left: 0,
          width: layout.sidebarWidth,
          bgcolor: 'background.paper',
          borderRight: 1,
          borderColor: 'divider',
          p: 2,
        }}
      >
        <Typography variant="h2" sx={{ px: 1, pb: 2 }} noWrap>
          {me ? me.tenantName : <Skeleton width="80%" />}
        </Typography>
        <List disablePadding sx={{ display: 'grid', gap: 0.5 }}>
          {NAVIGATION.map((item) => (
            <ListItemButton
              key={item.to}
              component={NavLink}
              to={item.to}
              end
              sx={{
                borderRadius: 1.5,
                '&.active': {
                  bgcolor: 'primary.main',
                  color: 'primary.contrastText',
                  '&:hover': { bgcolor: 'primary.dark' },
                },
              }}
            >
              <ListItemText primary={item.label} />
            </ListItemButton>
          ))}
        </List>
      </Box>
      <Box sx={{ ml: `${layout.sidebarWidth}px`, flex: 1, minWidth: 0 }}>
        <Box
          component="header"
          sx={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            px: layout.pagePadding,
            py: 2,
            bgcolor: 'background.paper',
            borderBottom: 1,
            borderColor: 'divider',
          }}
        >
          <Typography variant="h1" component="h1">
            {title}
          </Typography>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 2 }}>
            <Typography variant="body2" data-testid="signed-in-user">
              {isLoading ? <Skeleton width={160} /> : [name, role].filter(Boolean).join(' · ')}
            </Typography>
            <Button variant="outlined" size="small" onClick={signOut}>
              Sign out
            </Button>
          </Box>
        </Box>
        <Box component="main" sx={{ p: layout.pagePadding }}>
          {isLoading && <PageSkeleton />}
          {isError && (
            <ErrorAlert
              message="Your account could not be loaded."
              onRetry={() => void refetch()}
              actions={
                <Button color="inherit" size="small" onClick={signOut}>
                  Sign out
                </Button>
              }
            />
          )}
          {me && <Outlet />}
        </Box>
      </Box>
    </Box>
  );
}
