use super::*;
use axum::extract::ws::{Message, WebSocket, WebSocketUpgrade};
use tokio::sync::mpsc;

#[derive(Default)]
pub(crate) struct Relay(Mutex<HashMap<String, mpsc::Sender<Bytes>>>);

pub(crate) async fn connect(
    State(state): State<Shared>,
    headers: HeaderMap,
    upgrade: WebSocketUpgrade,
) -> ApiResult<Response> {
    let user = session(&state, &headers)?;
    Ok(upgrade
        .max_message_size(2048)
        .max_frame_size(2048)
        .on_upgrade(move |socket| serve(socket, state, user.uuid, headers)))
}

async fn serve(mut socket: WebSocket, state: Shared, id: String, headers: HeaderMap) {
    let (tx, mut rx) = mpsc::channel::<Bytes>(8);
    lock(&state.voice.0).insert(id.clone(), tx.clone());
    let mut second = Instant::now();
    let mut count = 0;
    let mut auth = tokio::time::interval(Duration::from_secs(30));
    loop {
        tokio::select! {
            _ = auth.tick() => {
                if session(&state, &headers).is_err() || !lock(&state.voice.0).get(&id).is_some_and(|s| s.same_channel(&tx)) {break;}
            }
            Some(audio) = rx.recv() => {
                if socket.send(Message::Binary(audio)).await.is_err() {break;}
            }
            packet = socket.recv() => {
                let Some(Ok(message)) = packet else {break};
                let Message::Binary(data) = message else {if matches!(message, Message::Close(_)){break;} continue};
                if second.elapsed() >= Duration::from_secs(1) {second = Instant::now(); count=0;}
                count+=1;
                if count>160 || data.len()!=1312 {break;}
                let Ok(to) = std::str::from_utf8(&data[..32]) else {continue};
                if !to.bytes().all(|b| b.is_ascii_hexdigit()) || to==id {continue;}
                let peer = lock(&state.voice.0).get(to).cloned();
                if let Some(peer)=peer {
                    if social::are_friends(&state.db(), &id, to).unwrap_or(false) {
                        let mut out = Vec::with_capacity(1312);
                        out.extend_from_slice(id.as_bytes());
                        out.extend_from_slice(&data[32..]);
                        let _ = peer.try_send(out.into());
                    }
                }
            }
        }
    }
    let mut peers = lock(&state.voice.0);
    if peers.get(&id).is_some_and(|s| s.same_channel(&tx)) {
        peers.remove(&id);
    }
}
