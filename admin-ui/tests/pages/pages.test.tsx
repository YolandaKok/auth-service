import { render, screen } from '@testing-library/react';
import { Component as InvitationsPage } from '../../src/pages/InvitationsPage';
import { Component as RolesPage } from '../../src/pages/RolesPage';
import { Component as TeamsPage } from '../../src/pages/TeamsPage';
import { Component as UsersPage } from '../../src/pages/UsersPage';

describe('placeholder pages', () => {
  it.each([
    ['Teams', TeamsPage, 'Teams will appear here.'],
    ['Users', UsersPage, 'Users will appear here.'],
    ['Roles and hierarchy', RolesPage, 'Roles and the hierarchy will appear here.'],
    ['Invitations', InvitationsPage, 'Invitations will appear here.'],
  ])('%s is an empty placeholder', (_name, Page, text) => {
    render(<Page />);

    expect(screen.getByTestId('placeholder-page')).toHaveTextContent(text);
  });
});
