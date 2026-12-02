import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './routes/App';
import './styles.css';

const root = document.getElementById('root');

if (!root) {
  throw new Error('밀핏의 화면을 표시할 요소를 찾을 수 없습니다.');
}

createRoot(root).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
