import { render, screen } from '@testing-library/react';
import { StatusBadge, toneOf } from './StatusBadge';

describe('StatusBadge', () => {
  it('range les statuts dans un ton, avec un défaut neutre', () => {
    expect(toneOf('AVAILABLE')).toBe('success');
    expect(toneOf('RESERVED')).toBe('warning');
    expect(toneOf('ACTIVE')).toBe('warning');
    expect(toneOf('COLLECTED')).toBe('done');
    expect(toneOf('DISPUTED')).toBe('danger');
    expect(toneOf('EXPIRED')).toBe('neutral');
    expect(toneOf(undefined)).toBe('neutral');
  });

  it('écrit toujours le statut en toutes lettres', () => {
    render(<StatusBadge status="AVAILABLE">Disponible</StatusBadge>);
    expect(screen.getByText('Disponible')).toBeInTheDocument();
  });
});
