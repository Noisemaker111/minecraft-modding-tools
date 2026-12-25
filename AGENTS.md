# Minecraft Modding Tools

Shared Minecraft version/loader knowledge, mod-loader tooling, and Java-vs-Blood reference oracle hub serving BOTH `mc-hyper` (pure-Blood server) and `mc-client-hyper` (pure-Blood client) (`SCOPE.md`, `ARCHITECTURE.md`, `bench/oracle/README.md`; `./mmt help` / `mmt.cmd` on Windows). CLI needs JDK 17+, porter/benches JDK 25+, Bun, Python 3.12+.

- Check: `./mmt dev test`, `./mmt dev oracle check --offline`, `./mmt dev oracle check --blood`, `./mmt dev oracle blood-compat --all-known` (legacy Rust layer check: `./mmt dev oracle registry-proof --local-layer`). Scratch goes in ignored `.runs/`.
- New Minecraft release: `./mmt dev releases` (`--check` only says whether we are behind) adds its change index, routes and pinned mod lists.
- Derive general rules from real game bytecode/captures only: no mod-specific rules, no learning from other ports, no runtime AI calls. Keep game files and credentials out of Git.
- One finished piece of work is one pull request into `main`: `gh pr create --fill`, then `gh pr merge --squash --auto`, which merges it when its checks pass.
