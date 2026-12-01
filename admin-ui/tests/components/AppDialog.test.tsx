import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { AppDialog } from '../../src/components/AppDialog';

function Harness() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button onClick={() => setOpen(true)}>Open dialog</button>
      <AppDialog open={open} title="Rename" onClose={() => setOpen(false)}>
        <input aria-label="Name" />
      </AppDialog>
    </>
  );
}

describe('AppDialog', () => {
  it('moves focus into the dialog and returns it to the trigger when closed', async () => {
    render(<Harness />);
    const trigger = screen.getByRole('button', { name: 'Open dialog' });

    await userEvent.click(trigger);
    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    expect(dialog).toContainElement(document.activeElement as HTMLElement);

    await userEvent.keyboard('{Escape}');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(trigger).toHaveFocus();
  });

  it('keeps focus inside the dialog when tabbing', async () => {
    render(<Harness />);
    await userEvent.click(screen.getByRole('button', { name: 'Open dialog' }));
    const dialog = await screen.findByRole('dialog');

    for (let i = 0; i < 5; i++) {
      await userEvent.tab();
      expect(dialog).toContainElement(document.activeElement as HTMLElement);
    }
  });
});
