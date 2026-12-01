import Skeleton from '@mui/material/Skeleton';
import Stack from '@mui/material/Stack';

/** Placeholder shown in place of content while data loads; there is no full-page spinner (UX-DR19). */
export function PageSkeleton() {
  return (
    <Stack spacing={2} aria-busy="true" aria-label="Loading" data-testid="page-skeleton">
      <Skeleton variant="rounded" height={48} />
      <Skeleton variant="rounded" height={160} />
      <Skeleton variant="rounded" height={160} />
    </Stack>
  );
}
