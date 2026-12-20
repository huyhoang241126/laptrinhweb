import React from 'react';
import ReactDOM from 'react-dom/client';
import '@/styles/globals.css';
import { USE_MOCKS } from '@/lib/config';
import { Providers } from '@/app/providers';
import { AppRouter } from '@/app/router';

async function prepare() {
  if (USE_MOCKS) {
    const { worker } = await import('./mocks/browser');
    return worker.start({ onUnhandledRequest: 'bypass' });
  }
  return Promise.resolve();
}

prepare().then(() => {
  ReactDOM.createRoot(document.getElementById('root')!).render(
    <React.StrictMode>
      <Providers>
        <AppRouter />
      </Providers>
    </React.StrictMode>,
  );
});
