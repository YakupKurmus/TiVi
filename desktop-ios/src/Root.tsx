import React from 'react';
import App from './App';
import MobileApp from './MobileApp';
import { useIsMobile } from './hooks';

export default function Root() {
  return useIsMobile() ? <MobileApp /> : <App />;
}
