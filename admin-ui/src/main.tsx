import CssBaseline from '@mui/material/CssBaseline';
import { ThemeProvider } from '@mui/material/styles';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { Provider } from 'react-redux';
import { RouterProvider } from 'react-router-dom';
import { store } from './app/store';
import { initAuth } from './features/auth/authClient';
import { router } from './routes/router';
import { theme } from './theme/theme';

function renderApp() {
  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <Provider store={store}>
          <RouterProvider router={router} />
        </Provider>
      </ThemeProvider>
    </StrictMode>,
  );
}

function renderStartupError() {
  // Keycloak could not be reached: say so instead of leaving a blank page.
  const root = document.getElementById('root')!;
  root.setAttribute('role', 'alert');
  root.textContent = 'Sign-in is not available right now. Reload the page to try again.';
}

// Nothing renders before sign-in: an unauthenticated visitor is redirected to Keycloak here.
initAuth().then(renderApp).catch(renderStartupError);
