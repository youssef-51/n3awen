import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import '../../shared/i18n/i18n';
import { useSession } from '../../shared/auth/session';
import { ChangePasswordSection } from './ChangePasswordSection';

async function fill(current: string, password: string, confirm: string) {
  await userEvent.type(screen.getByLabelText('Mot de passe actuel'), current);
  await userEvent.type(screen.getByLabelText('Nouveau mot de passe'), password);
  await userEvent.type(screen.getByLabelText('Confirmer le mot de passe'), confirm);
  await userEvent.click(screen.getByRole('button', { name: 'Changer le mot de passe' }));
}

describe('ChangePasswordSection', () => {
  beforeEach(() => useSession.getState().signOut());

  it("change le mot de passe et garde l'appareil connecté avec la nouvelle session", async () => {
    render(<ChangePasswordSection />);

    await fill('secret123', 'nouveau-mdp-2', 'nouveau-mdp-2');

    expect(await screen.findByRole('status')).toHaveTextContent('Mot de passe modifié');
    expect(useSession.getState().refreshToken).toBe('mock-refresh-token-2');
    expect(screen.getByLabelText('Mot de passe actuel')).toHaveValue('');
  });

  it('signale un mot de passe actuel incorrect et ne touche pas à la session', async () => {
    render(<ChangePasswordSection />);

    await fill('mauvais', 'nouveau-mdp-2', 'nouveau-mdp-2');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Le mot de passe actuel est incorrect.',
    );
    expect(useSession.getState().refreshToken).toBeNull();
  });

  it('refuse deux mots de passe différents', async () => {
    render(<ChangePasswordSection />);

    await fill('secret123', 'nouveau-mdp-2', 'autre-mdp-3');

    expect(
      await screen.findByText('Les deux mots de passe ne sont pas identiques.'),
    ).toBeInTheDocument();
  });
});
