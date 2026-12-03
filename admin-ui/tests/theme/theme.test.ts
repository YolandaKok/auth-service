import type { Theme } from '@mui/material/styles';
import { layout, theme } from '../../src/theme/theme';

describe('Warm Sunset theme', () => {
  it('uses the design palette, radius and system font stack', () => {
    expect(theme.palette.primary.main).toBe('#C2410C');
    expect(theme.palette.background.default).toBe('#FFF5EC');
    expect(theme.palette.text.primary).toBe('#3B1D12');
    expect(theme.shape.borderRadius).toBe(16);
    expect(theme.typography.fontFamily).toContain('-apple-system');
    expect(theme.spacing(1)).toBe('8px');
  });

  it('fixes the layout tokens', () => {
    expect(layout.sidebarWidth).toBe(240);
    expect(theme.spacing(layout.pagePadding)).toBe('32px');
    expect(layout.minWidth).toBe(1280);
  });

  it('styles the page with a minimum width and a visible primary focus ring', () => {
    const overrides = theme.components?.MuiCssBaseline?.styleOverrides as (t: Theme) => Record<string, unknown>;

    const styles = overrides(theme);

    expect(styles.body).toMatchObject({ minWidth: 1280 });
    expect(styles[':focus-visible']).toMatchObject({ outline: `2px solid ${theme.palette.primary.main}` });
  });
});
