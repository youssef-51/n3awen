// @vitest-environment node
import { readFileSync } from 'node:fs';
import { fileURLToPath, pathToFileURL } from 'node:url';
import openapiTS, { astToString } from 'openapi-typescript';
import { createConfig, lint } from '@redocly/openapi-core';
import { describe, expect, it } from 'vitest';

/**
 * Contrat OpenAPI (N3W-43) : docs/api/openapi.yaml est la source des types TypeScript du frontend.
 * Deux garanties : le fichier est un OpenAPI valide, et schema.d.ts est exactement ce que `npm run api:types`
 * en tire. Si ce test échoue après une modification de l'API : lancer `npm run api:types` et commiter schema.d.ts.
 */
const SPEC = fileURLToPath(new URL('../../../../docs/api/openapi.yaml', import.meta.url));
const SCHEMA = new URL('./schema.d.ts', import.meta.url);

describe('contrat OpenAPI', () => {
  it('docs/api/openapi.yaml est un OpenAPI valide, sans référence cassée', async () => {
    const config = await createConfig({ extends: ['minimal'] });
    const problems = await lint({ ref: SPEC, config });

    const errors = problems.filter((p) => p.severity === 'error');
    expect(errors.map((p) => `${p.location[0]?.pointer ?? ''} ${p.message}`)).toEqual([]);
  });

  it('schema.d.ts est à jour avec docs/api/openapi.yaml', async () => {
    const generated = astToString(await openapiTS(pathToFileURL(SPEC)));
    // la commande api:types ajoute un commentaire d'en-tête au fichier ; le reste doit être identique
    const committed = readFileSync(SCHEMA, 'utf8').replace(/^\/\*\*[\s\S]*?\*\/\n\n/, '');

    expect(committed).toBe(generated);
  });

  it("le format d'erreur ErrorResponse garde ses champs obligatoires (code, message, path)", () => {
    const yaml = readFileSync(SPEC, 'utf8');

    expect(yaml).toMatch(
      /ErrorResponse:\s*\n\s+type: object\s*\n\s+required: \[timestamp, status, code, message, path\]/,
    );
  });
});
