import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ErrorAlert } from '../../src/components/ErrorAlert';

describe('ErrorAlert', () => {
  it('is announced as an alert and retries on request', async () => {
    const onRetry = vi.fn();
    render(<ErrorAlert message="Could not load" onRetry={onRetry} />);

    expect(screen.getByRole('alert')).toHaveTextContent('Could not load');
    await userEvent.click(screen.getByRole('button', { name: 'Retry' }));

    expect(onRetry).toHaveBeenCalledOnce();
  });
});
