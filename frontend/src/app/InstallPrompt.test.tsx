import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import '../shared/i18n/i18n';
import { InstallPrompt } from './InstallPrompt';

function installable() {
  const prompt = vi.fn().mockResolvedValue(undefined);
  const event = Object.assign(new Event('beforeinstallprompt', { cancelable: true }), {
    prompt,
    userChoice: Promise.resolve({ outcome: 'accepted' as const }),
  });
  act(() => {
    window.dispatchEvent(event);
  });
  return { event, prompt };
}

afterEach(() => localStorage.clear());

describe('InstallPrompt', () => {
  it("n'affiche rien tant que le navigateur ne dit pas que l'appli est installable", () => {
    render(<InstallPrompt />);
    expect(screen.queryByRole('button', { name: 'Installer' })).not.toBeInTheDocument();
  });

  it("propose l'installation, puis déclenche la fenêtre d'installation du navigateur", async () => {
    render(<InstallPrompt />);
    const { event, prompt } = installable();

    expect(event.defaultPrevented).toBe(true);
    await userEvent.click(await screen.findByRole('button', { name: 'Installer' }));
    expect(prompt).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('button', { name: 'Installer' })).not.toBeInTheDocument();
  });

  it('« Plus tard » masque le bandeau et se souvient du refus', async () => {
    const { unmount } = render(<InstallPrompt />);
    installable();
    await userEvent.click(await screen.findByRole('button', { name: 'Plus tard' }));
    expect(screen.queryByRole('region')).not.toBeInTheDocument();
    unmount();

    render(<InstallPrompt />);
    installable();
    expect(screen.queryByRole('region')).not.toBeInTheDocument();
  });
});
