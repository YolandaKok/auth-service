import { renderHook } from '@testing-library/react';
import type { ReactNode } from 'react';
import { Provider } from 'react-redux';
import { useAppDispatch, useAppSelector } from '../../src/app/hooks';
import { makeStore } from '../../src/app/store';

describe('typed hooks', () => {
  it('select from and dispatch to the store', () => {
    const store = makeStore();
    const wrapper = ({ children }: { children: ReactNode }) => <Provider store={store}>{children}</Provider>;

    const { result } = renderHook(() => ({ api: useAppSelector((state) => state.api), dispatch: useAppDispatch() }), {
      wrapper,
    });

    expect(result.current.api).toBe(store.getState().api);
    expect(result.current.dispatch).toBe(store.dispatch);
  });
});
