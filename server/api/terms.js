// Public: the app shows this before first use. No sign-in needed because it is not personal.
const { terms } = require("../lib/terms");

module.exports = (req, res) => {
  res.setHeader("Cache-Control", "public, max-age=300");
  res.status(200).json(terms());
};
