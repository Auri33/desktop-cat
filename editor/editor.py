import io
import os
import subprocess
import sys
import tempfile
import wave
from pathlib import Path
from urllib.parse import urlsplit
from xml.etree import ElementTree
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

import miniaudio
from PIL import Image, ImageOps, ImageTk

ROOT = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parents[1]))
ASSETS = ROOT / "assets"
BASE = (Path(os.environ["LOCALAPPDATA"]) if sys.platform == "win32"
        else Path.home() / "Library/Application Support") / "DesktopCat"
CUSTOM = BASE / "custom"
xml = ElementTree.parse(ROOT / "android/res/values/interface.xml")
strings = {node.get("name"): node.text for node in xml.findall("string")}
NAMES = [strings[item.text.split("/")[-1]] for item in xml.find("./string-array[@name='coat_names']")]
FOLDERS = {17:"holiday", 18:"griffin", 19:"radio", 20:"wall-e", 21:"gizmo",
           22:"eve", 23:"chip", 24:"dale", 25:"frog-cat", 26:"pikachu"}


def write_file(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as handle:
        temp = Path(handle.name)
        handle.write(data)
    try:
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)


def decode(path, gain=1):
    audio = miniaudio.decode(path.read_bytes(), output_format=miniaudio.SampleFormat.SIGNED16,
                             nchannels=1, sample_rate=22050)
    if not 0 < len(audio.samples) <= 22050 * 22:
        raise ValueError("Выберите запись длительностью до 22 секунд.")
    if gain != 1:
        for i, sample in enumerate(audio.samples):
            audio.samples[i] = max(-32768, min(32767, round(sample * gain)))
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setparams((1, 2, 22050, 0, "NONE", ""))
        w.writeframes(audio.samples.tobytes())
    return buf.getvalue()


def read_playlist(text):
    result = []
    title = ""
    for line in text.lstrip("\ufeff").splitlines():
        line = line.strip()
        if line.startswith("#EXTINF:"):
            title = line.partition(",")[2].strip()
        elif line and not line.startswith("#"):
            if line.startswith(("http://", "https://")):
                result.append((title or line, line))
            title = ""
    return result


def playlist_bytes(stations):
    if len(stations) > 102:
        raise ValueError("Максимум 102 станции.")
    data = ["#EXTM3U"]
    seen = set()
    for title, url in stations:
        if not title or len(title) > 100 or any(c in title for c in "\r\n\0"):
            raise ValueError("Введите название станции до 100 символов.")
        if (not url.startswith(("http://", "https://")) or not urlsplit(url).hostname
                or len(url.encode()) > 4096 or any(c.isspace() for c in url)):
            raise ValueError("Укажите прямую ссылку HTTP или HTTPS без пробелов.")
        if url in seen:
            raise ValueError("Станция с таким адресом уже есть.")
        seen.add(url)
        data.extend(["#EXTINF:-1," + title, url])
    content = ("\n".join(data) + "\n").encode()
    if len(content) > 262144:
        raise ValueError("Плейлист превышает 256 КБ.")
    return content


class Editor(tk.Tk):
    def __init__(self):
        super().__init__()
        self.title("Desktop Cat · Редактор")
        self.geometry("850x610")
        self.minsize(790, 560)
        self.preview_player = None
        self.protocol("WM_DELETE_WINDOW", self.close)
        self.status = tk.StringVar(value="Изменения применятся при следующем запуске Desktop Cat.")
        style = ttk.Style(self)
        style.configure("TButton", padding=(9, 6))
        style.configure("TNotebook.Tab", padding=(18, 8))
        style.configure("Header.TLabel", font=("Segoe UI", 13, "bold"))
        tabs = ttk.Notebook(self)
        tabs.pack(fill="both", expand=True, padx=18, pady=(16, 8))
        coats = ttk.Frame(tabs, padding=16)
        stations = ttk.Frame(tabs, padding=16)
        tabs.add(coats, text="Окрасы и звуки")
        tabs.add(stations, text="Радиостанции")
        ttk.Label(self, textvariable=self.status).pack(anchor="w", padx=20, pady=(0, 15))
        self.chooser = ttk.Combobox(coats, values=NAMES, state="readonly", width=33)
        self.chooser.grid(row=0, column=0, sticky="ew", pady=(0, 10))
        self.chooser.current(0)
        self.chooser.bind("<<ComboboxSelected>>", self.refresh)
        self.picture = tk.Canvas(coats, width=270, height=270, bg="#e8ede9", highlightthickness=0)
        self.picture.grid(row=1, column=0, sticky="nsew")
        self.buttons(coats, 2, 0, [("Заменить…", self.image), ("Вернуть исходную", self.reset_image)])
        sounds = ttk.Frame(coats, padding=(22, 0, 0, 0))
        sounds.grid(row=0, column=1, rowspan=3, sticky="nsew")
        coats.columnconfigure(1, weight=1)
        coats.rowconfigure(1, weight=1)
        self.picture.bind("<Configure>", self.preview)
        ttk.Label(sounds, text="Звуки окраса", style="Header.TLabel").grid(row=0, column=0, sticky="w")
        self.clips = tk.Listbox(sounds, exportselection=False, height=12, borderwidth=0,
                                font=("Segoe UI", 11), selectbackground="#286650")
        self.clips.grid(row=1, column=0, sticky="nsew", pady=10)
        sounds.columnconfigure(0, weight=1)
        sounds.rowconfigure(1, weight=1)
        self.sound_controls = [
            self.buttons(sounds, 2, 0, [("Добавить…", self.add_sound), ("Заменить…", self.replace_sound),
                                        ("Удалить", self.remove_sound)]),
            self.buttons(sounds, 3, 0, [("Прослушать", self.play), ("Стоп", self.stop),
                                        ("Вернуть исходные", self.reset_sounds)])]
        gain = ttk.Frame(sounds)
        gain.grid(row=4, column=0, sticky="w", pady=4)
        self.sound_controls.append(gain)
        ttk.Label(gain, text="Громкость, %").pack(side="left")
        self.gain = tk.IntVar(value=100)
        ttk.Spinbox(gain, from_=0, to=300, textvariable=self.gain, width=6).pack(side="left", padx=8)
        ttk.Button(gain, text="Применить к записи", command=self.adjust).pack(side="left")
        self.tree = ttk.Treeview(stations, columns=("name", "url"), show="headings", selectmode="browse")
        for key, label, width in [("name", "Название", 230), ("url", "Адрес потока", 420)]:
            self.tree.heading(key, text=label)
            self.tree.column(key, width=width)
        self.tree.grid(row=0, column=0, columnspan=2, sticky="nsew")
        scroll = ttk.Scrollbar(stations, command=self.tree.yview)
        scroll.grid(row=0, column=2, sticky="ns")
        self.tree.configure(yscrollcommand=scroll.set)
        stations.rowconfigure(0, weight=1)
        stations.columnconfigure(1, weight=1)
        self.tree.bind("<<TreeviewSelect>>", self.show_station)
        self.title_field = ttk.Entry(stations, width=28)
        self.url_field = ttk.Entry(stations)
        self.title_field.grid(row=1, column=0, sticky="ew", pady=12)
        self.url_field.grid(row=1, column=1, sticky="ew", padx=(10, 0))
        self.buttons(stations, 2, 0, [
            ("Добавить", lambda: self.save_station(True)), ("Изменить", lambda: self.save_station(False)),
            ("Удалить", self.delete_station), ("Выше", lambda: self.move(-1)), ("Ниже", lambda: self.move(1))], 2)
        self.buttons(stations, 3, 0, [
            ("Импорт M3U…", self.import_m3u), ("Экспорт M3U…", self.export_m3u),
            ("Вернуть встроенные", self.reset_stations)], 2)
        self.station_file = CUSTOM / "stations.m3u"
        self.defaults = read_playlist((ASSETS / "radio/christmas.m3u").read_text(encoding="utf-8-sig"))
        self.reload_stations()
        self.refresh()

    def report_callback_exception(self, exc, value, traceback):
        messagebox.showerror("Desktop Cat", str(value), parent=self)

    def buttons(self, parent, row, column, actions, span=1):
        frame = ttk.Frame(parent)
        frame.grid(row=row, column=column, columnspan=span, sticky="w", pady=4)
        for label, func in actions:
            ttk.Button(frame, text=label, command=func).pack(side="left", padx=(0, 5))
        return frame

    def saved(self):
        self.status.set("Сохранено. Перезапустите Desktop Cat, чтобы применить изменения.")

    def refresh(self, event=None):
        self.stop()
        self.index = self.chooser.current()
        self.folder = ASSETS / FOLDERS.get(self.index, "meow")
        self.picture_path = CUSTOM / f"{self.index}.png"
        self.preview()
        for frame in self.sound_controls:
            for widget in frame.winfo_children():
                widget.configure(state="disabled" if self.index == 19 else "normal")
        self.files = [p for p in self.slots() if p.exists()]
        if not self.files:
            self.files = sorted(self.folder.glob("*.wav"))
            if self.index == 25:
                self.files += sorted((ASSETS / "meow").glob("*.wav"))[:3]
        self.clips.delete(0, "end")
        for path in self.files:
            with wave.open(str(path)) as clip:
                duration = clip.getnframes() / clip.getframerate()
            self.clips.insert("end", f"  {path.name}    ·    {duration:.1f} с")
        if self.files:
            self.clips.selection_set(0)
        elif self.index == 19:
            self.clips.insert("end", "Спотифон воспроизводит радио")

    def preview(self, event=None):
        canvas = self.picture
        canvas.delete("all")
        x, y = canvas.winfo_width() // 2, canvas.winfo_height() // 2
        path = self.picture_path if self.picture_path.exists() else self.folder / "portrait.png"
        if path.exists():
            with Image.open(path) as source:
                image = source.convert("RGBA")
            image.thumbnail((max(1, x*2-24), max(1, y*2-24)))
            self.photo = ImageTk.PhotoImage(image)
            canvas.create_image(x, y, image=self.photo)
        else:
            canvas.create_text(x, y, text=NAMES[self.index] + "\nВстроенная отрисовка",
                               fill="#41574e", justify="center", font=("Segoe UI", 12))

    def image(self):
        file = filedialog.askopenfilename(filetypes=[("Изображения", "*.png *.jpg *.jpeg *.webp *.bmp")])
        if not file:
            return
        with Image.open(file) as source:
            image = ImageOps.exif_transpose(source).convert("RGBA")
        image.thumbnail((800, 640), Image.Resampling.LANCZOS)
        if image.width > image.height * 1.33:
            image = ImageOps.pad(image, (image.width, round(image.width / 1.33)), color=(0,0,0,0))
        buf = io.BytesIO()
        image.save(buf, "PNG")
        write_file(self.picture_path, buf.getvalue())
        self.preview()
        self.saved()

    def reset_image(self):
        if self.picture_path.exists() and messagebox.askyesno("Сброс", "Удалить свою картинку этого окраса?"):
            self.picture_path.unlink()
            self.preview()
            self.saved()

    def slots(self):
        return [CUSTOM / f"{self.index}-{i}.wav" for i in range(16)]

    def selected(self):
        if not self.clips.curselection() or not self.files:
            raise ValueError("Выберите запись.")
        return self.clips.curselection()[0]

    def store(self, records, select=0):
        if not 1 <= len(records) <= 16:
            raise ValueError("В наборе должно быть от 1 до 16 звуков.")
        self.stop()
        slots = self.slots()
        for path, data in zip(slots, records):
            write_file(path, data)
        for path in slots[len(records):]:
            path.unlink(missing_ok=True)
        self.refresh()
        self.clips.selection_clear(0, "end")
        self.clips.selection_set(select)
        self.clips.see(select)
        self.saved()

    def choose_clip(self):
        return filedialog.askopenfilename(filetypes=[("Аудио", "*.mp3 *.wav *.ogg *.flac")])

    def add_sound(self):
        file = self.choose_clip()
        if file:
            self.store([decode(p) for p in self.files] + [decode(Path(file))], len(self.files))

    def replace_sound(self):
        index = self.selected()
        file = self.choose_clip()
        if file:
            self.store([decode(Path(file) if i == index else p) for i, p in enumerate(self.files)], index)

    def adjust(self):
        index = self.selected()
        if not 0 <= self.gain.get() <= 300:
            raise ValueError("Выберите громкость от 0 до 300 %.")
        self.store([decode(p, self.gain.get()/100 if i == index else 1) for i, p in enumerate(self.files)], index)
        self.gain.set(100)

    def remove_sound(self):
        index = self.selected()
        if messagebox.askyesno("Удаление", "Удалить выбранный звук из набора?"):
            self.store([decode(p) for i, p in enumerate(self.files) if i != index])

    def reset_sounds(self):
        if messagebox.askyesno("Сброс", "Вернуть исходные звуки этого окраса?"):
            self.stop()
            for path in self.slots():
                path.unlink(missing_ok=True)
            self.refresh()
            self.saved()

    def play(self):
        path = self.files[self.selected()]
        self.stop()
        if sys.platform == "win32":
            import winsound
            winsound.PlaySound(str(path), winsound.SND_FILENAME | winsound.SND_ASYNC)
        else:
            self.preview_player = subprocess.Popen(["/usr/bin/afplay", str(path)])

    def stop(self):
        if sys.platform == "win32":
            import winsound
            winsound.PlaySound(None, 0)
        elif self.preview_player and self.preview_player.poll() is None:
            self.preview_player.terminate()
            self.preview_player.wait()

    def close(self):
        self.stop()
        self.destroy()

    def reload_stations(self):
        path = self.station_file if self.station_file.exists() else BASE / "stations.m3u"
        self.station_source = path
        self.snapshot = path.read_bytes() if path.exists() else None
        self.stations = [] if path == self.station_file else self.defaults.copy()
        if self.snapshot:
            self.stations += read_playlist(self.snapshot.decode("utf-8-sig"))
        self.show_list()

    def show_list(self, selected=None):
        self.tree.delete(*self.tree.get_children())
        for i, station in enumerate(self.stations):
            self.tree.insert("", "end", iid=str(i), values=station)
        for field in [self.title_field, self.url_field]:
            field.delete(0,"end")
        if selected is not None and self.stations:
            item = str(min(selected, len(self.stations)-1))
            self.tree.selection_set(item)
            self.tree.see(item)

    def show_station(self, event):
        if not self.tree.selection():
            return
        station = self.stations[int(self.tree.selection()[0])]
        for field, value in zip([self.title_field, self.url_field], station):
            field.delete(0, "end")
            field.insert(0, value)

    def station_index(self):
        if not self.tree.selection():
            raise ValueError("Выберите станцию.")
        return int(self.tree.selection()[0])

    def save_list(self, stations, index):
        path = self.station_file if self.station_file.exists() else BASE / "stations.m3u"
        if path != self.station_source or (path.read_bytes() if path.exists() else None) != self.snapshot:
            self.reload_stations()
            raise ValueError("Список обновился в другом окне. Повторите изменение.")
        data = playlist_bytes(stations)
        write_file(self.station_file, data)
        self.station_source = self.station_file
        self.snapshot = data
        self.stations = stations
        self.show_list(index)
        self.saved()

    def save_station(self, append):
        stations = self.stations.copy()
        index = len(stations) if append else self.station_index()
        stations[index:index+1] = [(self.title_field.get().strip(), self.url_field.get().strip())]
        self.save_list(stations, index)

    def move(self, delta):
        index = self.station_index()
        dest = index + delta
        if 0 <= dest < len(self.stations):
            stations = self.stations.copy()
            stations[index], stations[dest] = stations[dest], stations[index]
            self.save_list(stations, dest)

    def delete_station(self):
        index = self.station_index()
        if messagebox.askyesno("Удаление", "Удалить выбранную станцию?"):
            stations = self.stations.copy()
            stations.pop(index)
            self.save_list(stations, index)

    def reset_stations(self):
        if messagebox.askyesno("Сброс", "Заменить список встроенными станциями?"):
            self.save_list(self.defaults.copy(), 0)

    def import_m3u(self):
        file = filedialog.askopenfilename(filetypes=[("M3U", "*.m3u *.m3u8")])
        if file:
            stations = self.stations.copy()
            known = {url for _, url in stations}
            for title, url in read_playlist(Path(file).read_text(encoding="utf-8-sig")):
                if url not in known:
                    stations.append((title, url))
                    known.add(url)
            if len(stations) == len(self.stations):
                raise ValueError("В файле нет новых HTTP(S)-станций.")
            self.save_list(stations, len(self.stations))

    def export_m3u(self):
        file = filedialog.asksaveasfilename(defaultextension=".m3u", filetypes=[("M3U", "*.m3u")])
        if file:
            write_file(Path(file), playlist_bytes(self.stations))


if __name__ == "__main__":
    Editor().mainloop()
