import assert from 'node:assert/strict';
import test from 'node:test';
import { getDb } from '../lib/db.ts';

test('managed URL TLS options cannot override the configured CA', () => {
  process.env.POSTGRES_DB = 'postgresql://test:p%40ss@db.example.test:25060/defaultdb?sslmode=require&application_name=explorer';
  process.env.DATABASE_CA_CERT = 'test CA';
  const config = new (getDb().Client)(getDb().options).connectionParameters;
  assert.deepEqual(config.ssl, { ca: 'test CA', rejectUnauthorized: true });
  assert.equal(config.application_name, 'explorer');
  assert.equal(config.password, 'p@ss');
});