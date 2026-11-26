config.customLaunchers = config.customLaunchers || {};
config.customLaunchers['ChromiumHeadlessAutoplay'] = { base: 'ChromiumHeadless', flags: ['--autoplay-policy=no-user-gesture-required'] };
config.browsers = ['ChromiumHeadlessAutoplay'];
