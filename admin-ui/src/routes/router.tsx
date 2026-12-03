import { createBrowserRouter } from 'react-router-dom';
import { MainLayout } from '../layouts/MainLayout';

/** Pages load on demand; each is an empty placeholder until its epic fills it in. */
export const router = createBrowserRouter([
  {
    path: '/',
    element: <MainLayout />,
    children: [
      { index: true, handle: { title: 'Teams' }, lazy: () => import('../pages/TeamsPage') },
      { path: 'users', handle: { title: 'Users' }, lazy: () => import('../pages/UsersPage') },
      { path: 'roles', handle: { title: 'Roles and hierarchy' }, lazy: () => import('../pages/RolesPage') },
      { path: 'invitations', handle: { title: 'Invitations' }, lazy: () => import('../pages/InvitationsPage') },
    ],
  },
]);
