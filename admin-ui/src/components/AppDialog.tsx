import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import { useId, type ReactNode } from 'react';

interface AppDialogProps {
  open: boolean;
  title: string;
  onClose: () => void;
  children: ReactNode;
  /** Primary action of the dialog, for example the confirm button. */
  actions?: ReactNode;
}

/**
 * The one dialog of the app. MUI traps focus inside it and returns focus to the element that opened it when it
 * closes (UX-DR20); Escape and Cancel close it with no change.
 */
export function AppDialog({ open, title, onClose, children, actions }: AppDialogProps) {
  const titleId = useId();
  return (
    <Dialog open={open} onClose={onClose} aria-labelledby={titleId} fullWidth maxWidth="sm">
      <DialogTitle id={titleId} variant="h2" component="h2">
        {title}
      </DialogTitle>
      <DialogContent>{children}</DialogContent>
      <DialogActions>
        <Button variant="outlined" onClick={onClose}>
          Cancel
        </Button>
        {actions}
      </DialogActions>
    </Dialog>
  );
}
