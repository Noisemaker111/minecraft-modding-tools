//! `mmt-layer`: shared pure-Rust ingestion crate owned by `modding-accelerator` (MMT).
//!
//! Both `mc-hyper` (server) and `mc-client-hyper` (client) depend directly on this crate
//! so every update to MMT's version change maps, loader bridges, port rules, pack fixes,
//! and performance patterns updates both runtimes from one source of truth.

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
}
