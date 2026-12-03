import Paper from '@mui/material/Paper';
import Typography from '@mui/material/Typography';

/** Empty page that a later epic fills in. */
export function PlaceholderPage({ description }: { description: string }) {
  return (
    <Paper
      variant="outlined"
      sx={{ p: 4, borderStyle: 'dashed', borderColor: 'divider' }}
      data-testid="placeholder-page"
    >
      <Typography variant="body1">{description}</Typography>
    </Paper>
  );
}
