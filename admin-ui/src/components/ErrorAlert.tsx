import Alert from '@mui/material/Alert';
import Button from '@mui/material/Button';
import type { ReactNode } from 'react';

interface ErrorAlertProps {
  message: string;
  onRetry: () => void;
  /** Extra actions next to Retry, for example Sign out. */
  actions?: ReactNode;
}

/** Inline error near the failed region, announced to assistive technology, with a Retry button (UX-DR19). */
export function ErrorAlert({ message, onRetry, actions }: ErrorAlertProps) {
  return (
    <Alert
      severity="error"
      role="alert"
      action={
        <>
          <Button color="inherit" size="small" onClick={onRetry}>
            Retry
          </Button>
          {actions}
        </>
      }
    >
      {message}
    </Alert>
  );
}
