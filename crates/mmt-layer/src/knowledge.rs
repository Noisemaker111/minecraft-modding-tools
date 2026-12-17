//! Typed parsers for MMT's live `knowledge/*.json` files so MC Hyper and
//! MC Client Hyper read loader rules, port fixes, renames, structural recipes,
//! pack repairs, and proven performance patterns straight from MMT.

use std::collections::BTreeMap;

use serde::Deserialize;
use serde_json::Value;

use crate::changes::read_json;
use crate::root::{MmtError, MmtRoot};

#[derive(Debug, Clone, Deserialize)]
pub struct LoaderCatalog {
    pub about: String,
    #[serde(default)]
    pub published: BTreeMap<String, Value>,
    #[serde(default)]
    pub entrypoints: Vec<LoaderRule>,
    #[serde(default)]
    pub expressions: Vec<LoaderRule>,
    #[serde(default)]
    pub types: Vec<LoaderRule>,
    #[serde(default)]
    pub events: Vec<LoaderRule>,
    #[serde(default)]
    pub statements: Vec<LoaderRule>,
    #[serde(default)]
    pub integrations: Vec<LoaderRule>,
    #[serde(default)]
    pub bridges: Vec<LoaderRule>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct LoaderRule {
    pub id: String,
    #[serde(default)]
    pub about: Option<String>,
    #[serde(default)]
    pub fabric: Option<Value>,
    #[serde(default)]
    pub neoforge: Option<Value>,
}

impl LoaderCatalog {
    pub fn total_rule_count(&self) -> usize {
        self.entrypoints.len()
            + self.expressions.len()
            + self.types.len()
            + self.events.len()
            + self.statements.len()
            + self.integrations.len()
            + self.bridges.len()
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct FixCatalog {
    pub version: u32,
    pub rules: Vec<FixRule>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct FixRule {
    pub id: String,
    #[serde(default)]
    pub provenance: Option<String>,
    #[serde(default)]
    pub jump: Option<String>,
    #[serde(default)]
    pub note: Option<String>,
    #[serde(rename = "inClass", default)]
    pub in_class: Option<Value>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct RenameRule {
    pub from: String,
    pub to: String,
    #[serde(default)]
    pub jump: Option<String>,
    #[serde(default)]
    pub skip: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct StructuralRecipe {
    pub id: String,
    #[serde(default)]
    pub jump: Option<String>,
    #[serde(default)]
    pub title: Option<String>,
    #[serde(rename = "match", default)]
    pub pattern: Option<String>,
    #[serde(default)]
    pub steps: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PerfPatternCatalog {
    pub schema: u32,
    pub patterns: Vec<PerfPattern>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PerfPattern {
    pub id: String,
    pub change: String,
    #[serde(default)]
    pub symptom: Option<Value>,
    #[serde(default)]
    pub gain: Option<Value>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PackFixCatalog {
    pub schema: u32,
    pub fixes: Vec<PackFix>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PackFix {
    pub id: String,
    pub loader: String,
    #[serde(default)]
    pub minecraft: Vec<String>,
    #[serde(default)]
    pub symptom: Option<String>,
}

#[derive(Debug, Clone)]
pub struct KnowledgeBase {
    pub loaders: LoaderCatalog,
    pub fixes: FixCatalog,
    pub renames: Vec<RenameRule>,
    pub structural: Vec<StructuralRecipe>,
    pub perf_patterns: PerfPatternCatalog,
    pub pack_fixes: PackFixCatalog,
}

impl KnowledgeBase {
    pub fn load(root: &MmtRoot) -> Result<Self, MmtError> {
        let dir = root.knowledge_dir();
        Ok(Self {
            loaders: read_json(&dir.join("loaders.json"))?,
            fixes: read_json(&dir.join("fixes.json"))?,
            renames: read_json(&dir.join("renames.json"))?,
            structural: read_json(&dir.join("structural.json"))?,
            perf_patterns: read_json(&dir.join("perf-patterns.json"))?,
            pack_fixes: read_json(&dir.join("pack-fixes.json"))?,
        })
    }

    pub fn active_renames(&self) -> Vec<&RenameRule> {
        self.renames.iter().filter(|r| !r.skip).collect()
    }

    pub fn client_structural_recipes(&self) -> Vec<&StructuralRecipe> {
        self.structural
            .iter()
            .filter(|r| {
                let hay = format!(
                    "{} {} {}",
                    r.id,
                    r.title.as_deref().unwrap_or(""),
                    r.pattern.as_deref().unwrap_or("")
                )
                .to_ascii_lowercase();
                hay.contains("render")
                    || hay.contains("hud")
                    || hay.contains("gui")
                    || hay.contains("model")
                    || hay.contains("screen")
                    || hay.contains("client")
            })
            .collect()
    }
}
