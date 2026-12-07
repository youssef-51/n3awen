import { isSoundMuted, playNotificationSound, setSoundMuted } from './sound';

afterEach(() => {
  window.localStorage.clear();
  vi.unstubAllGlobals();
});

function stubAudio() {
  const oscillator = { frequency: { value: 0 }, connect: vi.fn(), start: vi.fn(), stop: vi.fn() };
  const gain = {
    gain: { setValueAtTime: vi.fn(), exponentialRampToValueAtTime: vi.fn() },
    connect: vi.fn(),
  };
  oscillator.connect.mockReturnValue(gain);
  gain.connect.mockReturnValue(undefined);
  const context = {
    currentTime: 0,
    destination: {},
    createOscillator: vi.fn(() => oscillator),
    createGain: vi.fn(() => gain),
    close: vi.fn(),
  };
  vi.stubGlobal(
    'AudioContext',
    vi.fn(() => context),
  );
  return context;
}

describe('son des notifications', () => {
  it('joue deux notes brèves', () => {
    const context = stubAudio();

    playNotificationSound();

    expect(context.createOscillator).toHaveBeenCalledTimes(2);
  });

  it('se tait quand l’utilisateur l’a coupé', () => {
    const context = stubAudio();
    setSoundMuted(true);

    playNotificationSound();

    expect(isSoundMuted()).toBe(true);
    expect(context.createOscillator).not.toHaveBeenCalled();
  });

  it('ne casse rien quand le navigateur n’a pas d’audio ou le refuse', () => {
    vi.stubGlobal('AudioContext', undefined);
    expect(() => playNotificationSound()).not.toThrow();

    vi.stubGlobal(
      'AudioContext',
      vi.fn(() => {
        throw new Error('autoplay refusé');
      }),
    );
    expect(() => playNotificationSound()).not.toThrow();
  });
});
