import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import '../shared/i18n/i18n';
import App from './App';

describe('App', () => {
  it("affiche la page d'accueil", () => {
    render(
      <MemoryRouter>
        <App />
      </MemoryRouter>,
    );
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('N3awen');
  });
});
