// serve index.html for navigation routes such as /segmented
config.devServer = Object.assign({}, config.devServer, { historyApiFallback: true });
