import { render, screen, within } from '@testing-library/react';
import '../../shared/i18n/i18n';
import { QuartierDonut } from './QuartierDonut';

const rows = [
  { quartier: 'Guéliz', donations: 12, kg: 48 },
  { quartier: 'Médina', donations: 8, kg: 30.5 },
  { quartier: null, donations: 6, kg: 20 },
  { quartier: 'Agdal', donations: 5, kg: 18 },
  { quartier: 'Hivernage', donations: 4, kg: 12 },
  { quartier: 'Massira', donations: 2, kg: 6 },
  { quartier: 'Targa', donations: 2, kg: 4.5 },
  { quartier: 'Daoudiate', donations: 1, kg: 1 },
];

describe('QuartierDonut', () => {
  it('affiche le titre, la légende des parts avec dons, part et kilos', () => {
    render(<QuartierDonut rows={rows} locale="fr" />);

    expect(screen.getByText('Activité par quartier')).toBeInTheDocument();
    const legend = screen.getAllByRole('table')[0];
    const body = within(legend);
    // 8 quartiers : 5 parts nommées + « Autres quartiers » (Massira + Targa + Daoudiate = 5 dons sur 40)
    expect(body.getAllByRole('row')).toHaveLength(1 + 6); // en-tête + 6 parts
    const guéliz = body.getByRole('row', { name: /Guéliz/ });
    expect(within(guéliz).getByText('12')).toBeInTheDocument();
    expect(within(guéliz).getByText('30 %')).toBeInTheDocument(); // 12 / 40
    expect(within(guéliz).getByText('48')).toBeInTheDocument();
    expect(body.getByRole('row', { name: /Non précisé/ })).toBeInTheDocument();
    const others = body.getByRole('row', { name: /Autres quartiers/ });
    expect(within(others).getByText('5')).toBeInTheDocument();
    expect(within(others).getByText('13 %')).toBeInTheDocument(); // 5 / 40 = 12,5 -> 13
  });

  it('donne le détail de tous les quartiers dans un tableau pour les lecteurs d’écran', () => {
    render(<QuartierDonut rows={rows} locale="fr" />);

    const detail = screen.getByRole('table', { name: /Détail par quartier/ });
    expect(within(detail).getAllByRole('row')).toHaveLength(1 + 8);
    expect(within(detail).getByRole('row', { name: /Daoudiate/ })).toBeInTheDocument();
  });

  it('nomme chaque part dans la légende : la couleur ne porte pas l’identité seule', () => {
    render(<QuartierDonut rows={rows} locale="fr" />);

    for (const name of [
      'Guéliz',
      'Médina',
      'Non précisé',
      'Agdal',
      'Hivernage',
      'Autres quartiers',
    ]) {
      expect(within(screen.getAllByRole('table')[0]).getByText(name)).toBeInTheDocument();
    }
  });

  it('explique qu’il n’y a rien à montrer sans don', () => {
    render(<QuartierDonut rows={[]} locale="fr" />);

    expect(screen.getByText('Aucun don publié sur la période.')).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('supporte une réponse sans la liste par quartier', () => {
    render(<QuartierDonut rows={undefined} locale="fr" />);

    expect(screen.getByText('Aucun don publié sur la période.')).toBeInTheDocument();
  });
});
