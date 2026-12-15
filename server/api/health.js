module.exports = (req, res) => {
  res.status(200).json({
    ok: true,
    geminiKeySet: Boolean(process.env.GEMINI_API_KEY),
    googleClientSet: Boolean(process.env.GOOGLE_CLIENT_ID),
  });
};
