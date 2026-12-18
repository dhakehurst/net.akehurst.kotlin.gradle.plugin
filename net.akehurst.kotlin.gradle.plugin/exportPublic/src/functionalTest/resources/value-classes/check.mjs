// Copyright (C) 2026 Dr. David H. Akehurst (https://dr.david.h.akehurst.net)
// Licensed under the Apache License, Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0)
//
// Run by ExportPublicFunctionalTest with node: node check.mjs <path of the compiled module>.
// Checks that JavaScript gets value classes as objects of the exported class, and can pass them back.
import assert from 'node:assert/strict';
import { pathToFileURL } from 'node:url';

const m = await import(pathToFileURL(process.argv[2]).href);
const h = m.makeHolder();

assert.ok(h.name instanceof m.Label, 'property of a value class type');
assert.equal(h.name.value, 'a');
assert.equal(h['name'].value, 'a', 'dynamic read of the property');
assert.equal(h.name.length, 1, 'property of the value class');
assert.equal(h.nameN, null, 'nullable property');
assert.equal(h.names.asJsReadonlyArrayView()[1].value, 'c', 'List of a value class');
assert.ok(h.asNamed instanceof m.Label, 'value class as its interface');

const n = new m.Label('x');
assert.equal(m.roundTrip(n).value, 'x', 'value class passed in and returned');
assert.equal(m.nameOf(h.name), 'a', 'value class passed as its interface');
assert.equal(m.isLabel(h.asNamed), true);
assert.equal(h.withName(n).name.value, 'x', 'value class passed to a method');
assert.equal(new m.Holder(n, n, h.names).nameN.value, 'x', 'value class passed to a constructor');
assert.equal(m.makeName('y').equals(new m.Label('y')), true);
assert.equal(m.Label.Companion.of('z').value, 'z', 'companion function');
assert.equal(m.hiddenOf, undefined, 'a function that uses a value class that is not exported');
assert.equal(h.hiddenName, undefined, 'a method that uses a value class that is not exported');
console.log('value classes OK');
