# Minecraft Modding Tools

Version/loader rules and Java oracle shared by MC Hyper and Horizon (`SCOPE.md`, `ARCHITECTURE.md`; `./mmt help` / `mmt.cmd` on Windows). CLI needs JDK 17+, porter/benches JDK 25+, Bun, Python 3.12+.

- Check: `./mmt dev test`, `./mmt dev oracle check`, `./mmt dev oracle registry-proof --local-layer` (for unpublished lib changes). Scratch goes in ignored `.runs/`.
- Derive general rules from real game bytecode/captures only: no mod-specific rules, no learning from other ports, no runtime AI calls. Keep game files and credentials out of Git.
- Land with `door` on `main` (public repo).
