const providers = require("../lib/providers");

module.exports = (req, res) => {
  res.status(200).json({
    ok: true,
    geminiKeySet: Boolean(process.env.GEMINI_API_KEY),
    googleClientSet: true,
    providers: Object.keys(providers.PROVIDERS).filter(providers.configured), // names only, never keys
  });
};
