//! `mmt-layer`: shared pure-Rust ingestion crate owned by `modding-accelerator` (MMT).
//!
//! Shared contract for the server and client. Check each runtime manifest for
//! adoption and its lockfile for the resolved implementation revision.

pub mod changes;
pub mod knowledge;
pub mod root;
pub mod sha256;
pub mod snapshot;

pub use changes::{ChangeGraph, ChangeIndex, ChangeStep, StepCounts, StepEdge, VersionCatalog};
pub use knowledge::{
    FixCatalog, FixRule, KnowledgeBase, LoaderCatalog, LoaderRule, PackFix, PackFixCatalog,
    PerfPattern, PerfPatternCatalog, RenameRule, StructuralRecipe,
};
pub use root::{MmtError, MmtRoot};
pub use snapshot::{LayerFingerprint, MmtSnapshot, MmtSummary, RuntimeSide, hash_file_sha256};

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ingests_live_mmt_checkout_for_both_server_and_client() {
        let server = MmtSnapshot::load_default(RuntimeSide::Server).expect("load server snapshot");
        let client = MmtSnapshot::load_default(RuntimeSide::Client).expect("load client snapshot");

        let s = server.summary();
        let c = client.summary();

        assert_eq!(server.fingerprint, client.fingerprint);

        // Every versioned contract present in this checkout (registry-*,
        // crafting-remainders-*, neoforge-network-*) must be counted in the
        // aggregate fingerprint; older checkouts legitimately report zero.
        let versioned = std::fs::read_dir(server.root.knowledge_dir())
            .expect("knowledge dir")
            .filter_map(|e| e.ok())
            .filter(|e| {
                let name = e.file_name().to_string_lossy().to_string();
                e.path().is_file()
                    && name.ends_with(".json")
                    && ["registry-", "crafting-remainders-", "neoforge-network-"]
                        .iter()
                        .any(|p| name.starts_with(p))
            })
            .count();
        assert_eq!(
            server.fingerprint.hashed_files,
            8 + server.changes.step_count() + versioned,
            "fingerprint must hash the fixed files, every change step, and every versioned contract present"
        );
        assert!(s.indexed_versions >= 45, "expected >=45 indexed versions, got {}", s.indexed_versions);
        for ver in ["1.7.10", "1.12.2", "1.20.1", "1.21.1", "26.3"] {
            assert!(server.changes.versions.is_indexed(ver), "expected {ver} to be indexed");
        }
        assert!(s.change_steps >= 45, "expected >=45 change steps, got {}", s.change_steps);
        assert!(s.loader_rules >= 80, "expected >=80 loader rules, got {}", s.loader_rules);
        assert!(s.fix_rules >= 50, "expected >=50 fix rules, got {}", s.fix_rules);
        assert!(s.perf_patterns >= 10, "expected >=10 perf patterns, got {}", s.perf_patterns);
        assert!(c.client_structural_recipes >= 2, "expected client render/HUD structural recipes");

        // Cache keys stay distinct between server and client even for the same mod jar.
        let jar_hash = sha256::sha256_hex(b"example-mod-jar");
        let k_srv = server.derive_cache_key(&jar_hash, "1.21.1", "neoforge");
        let k_cli = client.derive_cache_key(&jar_hash, "1.21.1", "neoforge");
        assert_ne!(k_srv, k_cli);
    }

    #[test]
    fn routes_across_multi_era_change_graph() {
        let snap = MmtSnapshot::load_default(RuntimeSide::Both).expect("load snapshot");
        let route = snap.changes.route("1.12.2", "1.21.1").expect("route 1.12.2 -> 1.21.1");
        assert!(route.len() >= 10);
        assert_eq!(route.first().unwrap().from, "1.12.2");
        assert_eq!(route.last().unwrap().to, "1.21.1");

        let step = snap.changes.load_step("1.21", "1.21.1").expect("load 1.21 -> 1.21.1");
        assert_eq!(step.from, "1.21");
        assert_eq!(step.to, "1.21.1");
    }

    #[test]
    fn fingerprint_changes_when_mmt_knowledge_mutates() {
        let tmp = std::env::temp_dir().join(format!(
            "mmt-layer-mut-test-{}",
            std::process::id()
        ));
        let _ = std::fs::remove_dir_all(&tmp);
        let real = MmtRoot::discover(None).expect("real mmt root");

        // Copy only the files needed for a minimal synthetic MMT checkout.
        let kdst = tmp.join("knowledge");
        let cdst = tmp.join("coverage").join("changes");
        std::fs::create_dir_all(&kdst).unwrap();
        std::fs::create_dir_all(&cdst).unwrap();
        for name in [
            "loaders.json",
            "fixes.json",
            "renames.json",
            "structural.json",
            "perf-patterns.json",
            "pack-fixes.json",
        ] {
            std::fs::copy(real.knowledge_dir().join(name), kdst.join(name)).unwrap();
        }
        for name in ["versions.json", "index.json", "1.21__1.21.1.json"] {
            std::fs::copy(real.changes_dir().join(name), cdst.join(name)).unwrap();
        }

        let snap1 = MmtSnapshot::load(MmtRoot::discover(Some(&tmp)).unwrap(), RuntimeSide::Client).unwrap();
        let key1 = snap1.derive_cache_key("abc", "1.21.1", "neoforge");

        // Simulate Jon updating a rename rule in modding-accelerator.
        let renames_path = kdst.join("renames.json");
        let mut raw = std::fs::read_to_string(&renames_path).unwrap();
        raw.push('\n');
        std::fs::write(&renames_path, raw).unwrap();

        let snap2 = MmtSnapshot::load(MmtRoot::discover(Some(&tmp)).unwrap(), RuntimeSide::Client).unwrap();
        let key2 = snap2.derive_cache_key("abc", "1.21.1", "neoforge");

        assert_ne!(snap1.fingerprint.sha256_hex, snap2.fingerprint.sha256_hex);
        assert_ne!(key1, key2);

        let _ = std::fs::remove_dir_all(&tmp);
    }

    fn synthetic_mmt_root(name: &str) -> (std::path::PathBuf, std::path::PathBuf) {
        let tmp = std::env::temp_dir().join(format!("mmt-layer-{name}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&tmp);
        let real = MmtRoot::discover(None).expect("real mmt root");
        let kdst = tmp.join("knowledge");
        let cdst = tmp.join("coverage").join("changes");
        std::fs::create_dir_all(&kdst).unwrap();
        std::fs::create_dir_all(&cdst).unwrap();
        for name in [
            "loaders.json",
            "fixes.json",
            "renames.json",
            "structural.json",
            "perf-patterns.json",
            "pack-fixes.json",
        ] {
            std::fs::copy(real.knowledge_dir().join(name), kdst.join(name)).unwrap();
        }
        for name in ["versions.json", "index.json", "1.21__1.21.1.json"] {
            std::fs::copy(real.changes_dir().join(name), cdst.join(name)).unwrap();
        }
        (tmp, kdst)
    }

    fn fingerprint_at(root: &std::path::Path, side: RuntimeSide) -> LayerFingerprint {
        MmtSnapshot::load(MmtRoot::discover(Some(root)).unwrap(), side)
            .unwrap()
            .fingerprint
    }

    #[test]
    fn json_line_endings_do_not_change_runtime_identity() {
        let (tmp, knowledge) = synthetic_mmt_root("line-endings");
        let path = knowledge.join("registry-1.21.1.json");
        std::fs::write(&path, b"{\n\"slot\":3\n}\n").unwrap();
        let base = fingerprint_at(&tmp, RuntimeSide::Server);
        std::fs::write(&path, b"{\r\n\"slot\":3\r\n}\r\n").unwrap();
        assert_eq!(base, fingerprint_at(&tmp, RuntimeSide::Client));
        std::fs::write(&path, b"{\r\n\"slot\":4\r\n}\r\n").unwrap();
        assert_ne!(base, fingerprint_at(&tmp, RuntimeSide::Client));
        std::fs::remove_dir_all(tmp).unwrap();
    }

    #[test]
    fn versioned_contracts_affect_fingerprint_add_change_remove_both_sides() {
        for (contract, file) in [
            ("registry", "registry-1.21.1.json"),
            ("crafting-remainders", "crafting-remainders-1.21.1.json"),
            ("neoforge-network", "neoforge-network-1.21.1.json"),
        ] {
            let (tmp, kdst) = synthetic_mmt_root(&format!("versioned-{contract}"));

            // Older fixture set with no versioned contracts must still load,
            // and both runtime sides must agree on its fingerprint.
            let baseline_srv = fingerprint_at(&tmp, RuntimeSide::Server);
            let baseline_cli = fingerprint_at(&tmp, RuntimeSide::Client);
            assert_eq!(baseline_srv, baseline_cli, "{contract}: fixture without contracts must load identically for both sides");
            assert_eq!(baseline_srv.hashed_files, 9, "{contract}: 6 knowledge files + versions + index + 1 step");

            // Add the contract.
            let path = kdst.join(file);
            std::fs::write(&path, "{\"contract\":1}\n").unwrap();
            for side in [RuntimeSide::Server, RuntimeSide::Client] {
                let added = fingerprint_at(&tmp, side);
                assert_ne!(added.sha256_hex, baseline_srv.sha256_hex, "{contract}: adding must change fingerprint ({side:?})");
                assert_eq!(added.hashed_files, baseline_srv.hashed_files + 1, "{contract}: adding must hash one more file ({side:?})");
            }
            let added = fingerprint_at(&tmp, RuntimeSide::Server);
            assert_eq!(added, fingerprint_at(&tmp, RuntimeSide::Client), "{contract}: sides must agree after adding");

            // Neighbours outside the three versioned families stay out.
            std::fs::write(kdst.join("unrelated-1.21.1.json"), "{\"contract\":2}\n").unwrap();
            std::fs::write(kdst.join("registry-1.21.1.txt"), "not json\n").unwrap();
            assert_eq!(fingerprint_at(&tmp, RuntimeSide::Server), added, "{contract}: unrelated/non-JSON files must be ignored");
            std::fs::remove_file(kdst.join("unrelated-1.21.1.json")).unwrap();
            std::fs::remove_file(kdst.join("registry-1.21.1.txt")).unwrap();

            // Change the contract content.
            std::fs::write(&path, "{\"contract\":2}\n").unwrap();
            for side in [RuntimeSide::Server, RuntimeSide::Client] {
                let changed = fingerprint_at(&tmp, side);
                assert_ne!(changed.sha256_hex, added.sha256_hex, "{contract}: modifying must change fingerprint ({side:?})");
                assert_ne!(changed.sha256_hex, baseline_srv.sha256_hex, "{contract}: modified fingerprint must differ from baseline ({side:?})");
                assert_eq!(changed.hashed_files, added.hashed_files, "{contract}: modifying must not change hashed file count ({side:?})");
            }
            let srv = MmtSnapshot::load(MmtRoot::discover(Some(&tmp)).unwrap(), RuntimeSide::Server).unwrap();
            let cli = MmtSnapshot::load(MmtRoot::discover(Some(&tmp)).unwrap(), RuntimeSide::Client).unwrap();
            assert_ne!(
                srv.derive_cache_key("abc", "1.21.1", "neoforge"),
                cli.derive_cache_key("abc", "1.21.1", "neoforge"),
                "{contract}: cache keys must stay distinct between sides"
            );

            // Removed control: removing the contract restores the baseline exactly.
            std::fs::remove_file(&path).unwrap();
            assert_eq!(fingerprint_at(&tmp, RuntimeSide::Server), baseline_srv, "{contract}: removal must restore the baseline fingerprint");
            assert_eq!(fingerprint_at(&tmp, RuntimeSide::Client), baseline_cli, "{contract}: removal must restore the baseline fingerprint");

            let _ = std::fs::remove_dir_all(&tmp);
        }
    }

    #[test]
    fn versioned_contracts_fingerprint_is_deterministic_across_creation_order() {
        let contracts = [
            ("registry-1.21.1.json", "{\"registry\":1}\n"),
            ("crafting-remainders-1.21.1.json", "{\"remainders\":1}\n"),
            ("neoforge-network-1.21.1.json", "{\"network\":1}\n"),
            ("registry-1.20.1.json", "{\"registry\":0}\n"),
        ];
        let (tmp_a, k_a) = synthetic_mmt_root("versioned-order-a");
        for (name, content) in contracts {
            std::fs::write(k_a.join(name), content).unwrap();
        }
        let (tmp_b, k_b) = synthetic_mmt_root("versioned-order-b");
        for &(name, content) in contracts.iter().rev() {
            std::fs::write(k_b.join(name), content).unwrap();
        }
        for side in [RuntimeSide::Server, RuntimeSide::Client, RuntimeSide::Both] {
            assert_eq!(
                fingerprint_at(&tmp_a, side),
                fingerprint_at(&tmp_b, side),
                "same contracts in different creation order must fingerprint identically ({side:?})"
            );
        }
        assert_eq!(fingerprint_at(&tmp_a, RuntimeSide::Server).hashed_files, 13);
        let _ = std::fs::remove_dir_all(&tmp_a);
        let _ = std::fs::remove_dir_all(&tmp_b);
    }
}
