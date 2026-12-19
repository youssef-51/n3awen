import { landingPath } from './landing';

describe('landingPath', () => {
  it.each([
    ['DONOR', 'ACTIVE', '/donations/new'],
    ['ASSOCIATION', 'ACTIVE', '/donations'],
    ['ASSOCIATION', 'PENDING', '/association/verification'],
    ['ASSOCIATION', undefined, '/association/verification'],
    ['ADMIN', 'ACTIVE', '/admin/associations'],
  ] as const)('%s (%s) arrive sur %s', (role, status, path) => {
    expect(landingPath(role, status)).toBe(path);
  });
});
