// Browser tests drive real MSE timing, so allow more than mocha's 2s default per test.
config.client = config.client || {};
config.client.mocha = Object.assign(config.client.mocha || {}, { timeout: 30000 });
