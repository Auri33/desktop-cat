use std::{
    fs::File,
    io::{self, Read, Seek, SeekFrom},
    os::windows::process::CommandExt,
    path::{Path, PathBuf},
    process::{Child, Command, Stdio},
    sync::{
        atomic::{AtomicBool, AtomicI8, AtomicU8, Ordering},
        Arc, Mutex,
    },
    thread,
    time::Duration,
};
use symphonia::core::{
    audio::SampleBuffer,
    codecs::DecoderOptions,
    formats::FormatOptions,
    io::{MediaSource, MediaSourceStream},
    meta::MetadataOptions,
    probe::Hint,
};

const MAX_BYTES: usize = 262_144;
pub const MAX_STATIONS: usize = 100;
pub const VOLUMES: [u8; 5] = [0, 25, 50, 75, 100];

#[derive(Clone)]
pub struct Station {
    pub name: String,
    pub url: String,
}

pub fn defaults() -> Vec<Station> {
    parse(include_str!("../assets/radio/christmas.m3u"))
}

fn parse(contents: &str) -> Vec<Station> {
    let mut stations: Vec<Station> = Vec::new();
    let mut title = None;
    for raw in contents.trim_start_matches('\u{feff}').lines() {
        let line = raw.trim();
        if let Some((_, name)) = line
            .strip_prefix("#EXTINF:")
            .and_then(|line| line.split_once(','))
        {
            title = Some(name.trim());
        } else if !line.is_empty() && !line.starts_with('#') {
            let name = title.take().filter(|name| !name.is_empty()).unwrap_or(line);
            if !(line.starts_with("https://") || line.starts_with("http://"))
                || line.contains(char::is_whitespace)
                || line.len() > 4096
                || stations.iter().any(|station| station.url == line)
            {
                continue;
            }
            stations.push(Station {
                name: name.chars().take(100).collect(),
                url: line.to_owned(),
            });
            if stations.len() == MAX_STATIONS + 2 {
                break;
            }
        }
    }
    stations
}

pub fn load(path: &Path) -> io::Result<Vec<Station>> {
    let mut bytes = Vec::new();
    File::open(path)?
        .take((MAX_BYTES + 1) as u64)
        .read_to_end(&mut bytes)?;
    if bytes.len() > MAX_BYTES {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "Playlist too large",
        ));
    }
    Ok(parse(&String::from_utf8_lossy(&bytes)))
}

pub fn save(path: &Path, stations: &[Station]) -> io::Result<()> {
    let mut data = String::from("#EXTM3U\n");
    for station in stations {
        data.push_str(&format!("#EXTINF:-1,{}\n{}\n", station.name, station.url));
    }
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir)?;
    }
    std::fs::write(path, data)
}

struct HttpClient(Child);

impl Drop for HttpClient {
    fn drop(&mut self) {
        let _ = self.0.kill();
        let _ = self.0.wait();
    }
}

struct NetworkAudio(Mutex<Box<dyn Read + Send>>);

impl Read for NetworkAudio {
    fn read(&mut self, data: &mut [u8]) -> io::Result<usize> {
        self.0.get_mut().unwrap().read(data)
    }
}

impl Seek for NetworkAudio {
    fn seek(&mut self, _: SeekFrom) -> io::Result<u64> {
        Err(io::Error::from(io::ErrorKind::Unsupported))
    }
}

impl MediaSource for NetworkAudio {
    fn is_seekable(&self) -> bool {
        false
    }
    fn byte_len(&self) -> Option<u64> {
        None
    }
}

pub const EQ_LEVELS: [i8; 5] = [-6, -3, 0, 3, 6];

#[derive(Default)]
struct Equalizer {
    state: Vec<[f32; 2]>,
    rate: u32,
    coefficients: [f32; 2],
}

impl Equalizer {
    fn apply(&mut self, samples: &mut [f32], channels: usize, rate: u32, db: [i8; 3]) {
        if self.rate != rate || self.state.len() != channels {
            self.rate = rate;
            self.state = vec![[0.; 2]; channels];
            self.coefficients =
                [250., 4000.].map(|hz| 1. - (-std::f32::consts::TAU * hz / rate as f32).exp());
        }
        let [bass, mids, treble] = db.map(|db| 10_f32.powf(db as f32 / 20.));
        for frame in samples.chunks_exact_mut(channels) {
            for (sample, state) in frame.iter_mut().zip(&mut self.state) {
                let [low, below_high] = state;
                *low += self.coefficients[0] * (*sample - *low);
                *below_high += self.coefficients[1] * (*sample - *below_high);
                if db != [0; 3] {
                    let mixed = bass * *low
                        + mids * (*below_high - *low)
                        + treble * (*sample - *below_high);
                    let magnitude = mixed.abs();
                    *sample = if magnitude <= 0.85 {
                        mixed
                    } else {
                        mixed.signum() * (0.85 + 0.15 * (1. - (-(magnitude - 0.85) / 0.15).exp()))
                    };
                }
            }
        }
    }
}

pub struct Player {
    cancelled: Arc<AtomicBool>,
    volume: Arc<AtomicU8>,
    eq: Arc<[AtomicI8; 3]>,
    progress: Arc<AtomicU8>,
}

impl Player {
    pub fn start(station: &Station, volume: u8, bands: [i8; 3]) -> io::Result<Self> {
        let cancelled = Arc::new(AtomicBool::new(false));
        let volume = Arc::new(AtomicU8::new(volume));
        let progress = Arc::new(AtomicU8::new(0));
        let eq = Arc::new(bands.map(AtomicI8::new));
        let gains = eq.clone();
        let (stop, level, state) = (cancelled.clone(), volume.clone(), progress.clone());
        let url = station.url.clone();
        thread::Builder::new()
            .name("desktop-cat-radio".into())
            .spawn(move || {
                let _result = stream(&url, &stop, &level, &gains, &state);
                state.store(2, Ordering::Relaxed);
            })?;
        Ok(Self {
            cancelled,
            volume,
            eq,
            progress,
        })
    }

    pub fn volume(&self, volume: u8) {
        self.volume.store(volume, Ordering::Relaxed);
    }

    pub fn equalize(&self, bands: [i8; 3]) {
        for (setting, gain) in self.eq.iter().zip(bands) {
            setting.store(gain, Ordering::Relaxed);
        }
    }

    pub fn active(&self) -> bool {
        self.progress.load(Ordering::Relaxed) < 2
    }

    pub fn playing(&self) -> bool {
        self.progress.load(Ordering::Relaxed) == 1
    }
}

impl Drop for Player {
    fn drop(&mut self) {
        self.cancelled.store(true, Ordering::Relaxed);
    }
}

fn stream(
    url: &str,
    stop: &AtomicBool,
    volume: &AtomicU8,
    eq: &[AtomicI8; 3],
    state: &AtomicU8,
) -> Result<(), Box<dyn std::error::Error>> {
    let system = std::env::var_os("SystemRoot")
        .map(PathBuf::from)
        .ok_or("SystemRoot missing")?;
    let mut downloader = HttpClient(
        Command::new(system.join("System32/curl.exe"))
            .args([
                "--disable",
                "--fail",
                "--silent",
                "--location",
                "--no-buffer",
                "--user-agent",
                "DesktopCatRadio/1.0",
                "--max-redirs",
                "5",
                "--connect-timeout",
                "8",
                "--speed-limit",
                "128",
                "--speed-time",
                "5",
                "--proto",
                "=http,https",
                "--proto-redir",
                "=http,https",
                "--url",
                url,
            ])
            .creation_flags(0x0800_0000)
            .stdin(Stdio::null())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()?,
    );
    let response = downloader
        .0
        .stdout
        .take()
        .ok_or("Missing response stream")?;
    let hint = Hint::new();
    let source = NetworkAudio(Mutex::new(Box::new(response)));
    let stream = MediaSourceStream::new(Box::new(source), Default::default());
    let mut format = symphonia::default::get_probe()
        .format(
            &hint,
            stream,
            &FormatOptions::default(),
            &MetadataOptions::default(),
        )?
        .format;
    let track = format.default_track().ok_or("Stream has no audio track")?;
    let mut decoder =
        symphonia::default::get_codecs().make(&track.codec_params, &DecoderOptions::default())?;
    let track_id = track.id;
    let output = rodio::OutputStreamBuilder::open_default_stream()?;
    let sink = rodio::Sink::connect_new(output.mixer());
    let mut equalizer = Equalizer::default();
    while !stop.load(Ordering::Relaxed) {
        sink.set_volume(volume.load(Ordering::Relaxed) as f32 / 100.);
        if sink.len() >= 16 {
            thread::sleep(Duration::from_millis(12));
            continue;
        }
        let packet = format.next_packet()?;
        if packet.track_id() != track_id {
            continue;
        }
        let decoded = match decoder.decode(&packet) {
            Ok(decoded) => decoded,
            Err(symphonia::core::errors::Error::DecodeError(_)) => continue,
            Err(error) => return Err(error.into()),
        };
        let spec = *decoded.spec();
        let mut samples = SampleBuffer::<f32>::new(decoded.capacity() as u64, spec);
        samples.copy_interleaved_ref(decoded);
        if stop.load(Ordering::Relaxed) {
            break;
        }
        let channels = spec.channels.count();
        let db = std::array::from_fn(|band| eq[band].load(Ordering::Relaxed));
        let mut pcm = samples.samples().to_vec();
        equalizer.apply(&mut pcm, channels, spec.rate, db);
        sink.append(rodio::buffer::SamplesBuffer::new(
            channels as u16,
            spec.rate,
            pcm,
        ));
        state.store(1, Ordering::Relaxed);
    }
    Ok(())
}
