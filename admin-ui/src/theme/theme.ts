import { createTheme } from '@mui/material/styles';

/** Warm Sunset tokens from DESIGN.md. The only place where colors are written as hex. */
const tokens = {
  primary: '#C2410C',
  onPrimary: '#FFFFFF',
  secondary: '#9D174D',
  accent: '#F59E0B',
  onAccent: '#3B1D12',
  background: '#FFF5EC',
  surface: '#FFFFFF',
  text: '#3B1D12',
  success: '#2F7D32',
  warning: '#8A5300',
  error: '#B91C1C',
  border: '#F0DCCB',
};

export const layout = {
  sidebarWidth: 240,
  pagePadding: 4, // theme.spacing units: 32px
  minWidth: 1280,
};

const fontFamily = '-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif';

export const theme = createTheme({
  palette: {
    primary: { main: tokens.primary, contrastText: tokens.onPrimary },
    secondary: { main: tokens.secondary, contrastText: tokens.onPrimary },
    success: { main: tokens.success },
    warning: { main: tokens.warning },
    error: { main: tokens.error },
    background: { default: tokens.background, paper: tokens.surface },
    text: { primary: tokens.text },
    divider: tokens.border,
    accent: { main: tokens.accent, contrastText: tokens.onAccent },
  },
  shape: { borderRadius: 16 },
  spacing: 8,
  typography: {
    fontFamily,
    h1: { fontSize: 24, fontWeight: 700, lineHeight: 1.25 },
    h2: { fontSize: 18, fontWeight: 600, lineHeight: 1.3 },
    body1: { fontSize: 14, lineHeight: 1.5 },
    body2: { fontSize: 14, lineHeight: 1.5 },
    caption: { fontSize: 12, fontWeight: 600, lineHeight: 1.3, letterSpacing: '0.02em' },
    button: { textTransform: 'none', fontWeight: 600 },
  },
  components: {
    MuiCssBaseline: {
      styleOverrides: (t) => ({
        body: { minWidth: layout.minWidth, color: t.palette.text.primary },
        // Visible primary focus ring on every focusable element (WCAG 2.1 AA).
        ':focus-visible': { outline: `2px solid ${t.palette.primary.main}`, outlineOffset: 2 },
      }),
    },
    MuiButton: {
      defaultProps: { disableElevation: true },
      styleOverrides: { root: { borderRadius: 9999 } },
    },
    MuiPaper: {
      styleOverrides: { root: ({ theme: t }) => ({ border: `1px solid ${t.palette.divider}`, backgroundImage: 'none' }) },
    },
    MuiDialog: {
      styleOverrides: {
        paper: { boxShadow: '0 8px 30px rgba(59,29,18,.25)' },
        root: { '& .MuiBackdrop-root': { backgroundColor: 'rgba(59,29,18,.5)' } },
      },
    },
    MuiAlert: {
      styleOverrides: { root: { borderRadius: 12 } },
    },
  },
});

declare module '@mui/material/styles' {
  interface Palette {
    accent: Palette['primary'];
  }
  interface PaletteOptions {
    accent?: PaletteOptions['primary'];
  }
}
