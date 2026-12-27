//! Bounded read-only Aether registry lookups. No login data or server addresses.
use crate::cosmetics::CapeChoice;
use std::{
    collections::HashMap,
    io::Read,
    sync::mpsc::{Receiver, TryRecvError, sync_channel},
    time::{Duration, Instant},
};

type Matches = HashMap<u128, CapeChoice>;
type Pending = (Vec<u128>, Receiver<Option<Matches>>);

#[derive(Default)]
pub struct SharedCapes {
    pending: Option<Pending>,
    next: Option<Instant>,
    entries: HashMap<u128, (Instant, Option<CapeChoice>)>,
}

impl SharedCapes {
    pub fn cape(&self, id: u128) -> Option<CapeChoice> {
        self.entries.get(&id)?.1
    }
    pub fn tick(
        &mut self,
        now: Instant,
        allowed: bool,
        own: Option<u128>,
        players: impl Iterator<Item = u128>,
    ) {
        static ENABLED: std::sync::LazyLock<bool> = std::sync::LazyLock::new(|| {
            std::env::var_os("AETHER_SHARED_CAPES").as_deref() == Some(std::ffi::OsStr::new("1"))
        });
        if !allowed || !*ENABLED {
            self.pending = None;
            self.entries.clear();
            return;
        }
        if let Some((ids, rx)) = &self.pending {
            match rx.try_recv() {
                Err(TryRecvError::Empty) => return,
                Ok(Some(found)) => {
                    for id in ids {
                        self.entries.insert(*id, (now, found.get(id).copied()));
                    }
                }
                _ => self.next = Some(now + Duration::from_secs(15)),
            }
            self.pending = None;
        }
        if self.next.is_some_and(|at| now < at) {
            return;
        }
        self.next = Some(now + Duration::from_secs(2));
        self.entries
            .retain(|_, (at, _)| now.duration_since(*at).as_secs() < 90);
        let ids: Vec<_> = players
            .filter(|id| {
                Some(*id) != own
                    && self.entries.get(id).is_none_or(|(at, choice)| {
                        now.duration_since(*at).as_secs() >= if choice.is_some() { 60 } else { 20 }
                    })
            })
            .take(32)
            .collect();
        if ids.is_empty() {
            return;
        }
        let (tx, rx) = sync_channel(1);
        let keys = ids
            .iter()
            .map(|id| format!("{id:032x}"))
            .collect::<Vec<_>>();
        self.pending = Some((ids, rx));
        std::thread::spawn(move || {
            let _ = tx.send(read(&keys));
        });
    }
}

fn read(keys: &[String]) -> Option<Matches> {
    let client = reqwest::blocking::Client::builder()
        .timeout(Duration::from_secs(7))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .ok()?;
    let response = client
        .post("https://aether-capes.aakashgalex07.workers.dev/v1/read")
        .header("Content-Type", "application/json")
        .body(serde_json::to_vec(keys).ok()?)
        .send()
        .ok()?
        .error_for_status()
        .ok()?;
    let mut body = Vec::new();
    response.take(360001).read_to_end(&mut body).ok()?;
    if body.len() > 360000 {
        return None;
    }
    parse(keys, &body)
}
fn parse(keys: &[String], body: &[u8]) -> Option<Matches> {
    let data: HashMap<String, String> = serde_json::from_slice(body).ok()?;
    Some(
        keys.iter()
            .filter_map(|key| {
                let id = data.get(key)?;
                if !matches!(
                    id.as_str(),
                    "midnight" | "crimson" | "void" | "frost" | "aurora" | "relic" | "pixel"
                ) {
                    return None;
                }
                Some((
                    u128::from_str_radix(key, 16).ok()?,
                    CapeChoice::from_item(id)?,
                ))
            })
            .collect(),
    )
}

#[test]
fn restrict_response_to_requested_players_and_builtin_art() {
    let keys = vec!["a".to_owned(), "b".to_owned()];
    let found = parse(&keys, br#"{"a":"frost","b":"local_secret","c":"void"}"#).unwrap();
    assert_eq!(found.len(), 1);
    assert_eq!(found.get(&10).copied(), CapeChoice::from_item("frost"));
}
