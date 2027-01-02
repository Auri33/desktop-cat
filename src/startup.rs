use super::wide;
use std::{io, os::windows::ffi::OsStrExt, ptr::null_mut};
use winapi::um::{winnt::REG_SZ, winreg::*};

const RUN: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";
const NAME: &str = "DesktopCat";

fn command() -> io::Result<Vec<u16>> {
    let path = std::env::current_exe()?;
    let mut value = vec![34];
    value.extend(path.as_os_str().encode_wide());
    value.extend([34, 0]);
    Ok(value)
}

fn registered(key: &str) -> io::Result<bool> {
    let mut data = vec![0u16; 32772];
    let mut bytes = (data.len() * 2) as u32;
    let status = unsafe {
        RegGetValueW(
            HKEY_CURRENT_USER,
            wide(key).as_ptr(),
            wide(NAME).as_ptr(),
            RRF_RT_REG_SZ,
            null_mut(),
            data.as_mut_ptr().cast(),
            &mut bytes,
        )
    };
    match status {
        0 => Ok(data[..bytes as usize / 2] == command()?),
        2 => Ok(false), // ERROR_FILE_NOT_FOUND
        code => Err(io::Error::from_raw_os_error(code)),
    }
}

fn set(key: &str, on: bool) -> io::Result<()> {
    let key = wide(key);
    let name = wide(NAME);
    let status = unsafe {
        if on {
            let value = command()?;
            RegSetKeyValueW(
                HKEY_CURRENT_USER,
                key.as_ptr(),
                name.as_ptr(),
                REG_SZ,
                value.as_ptr().cast(),
                (value.len() * 2) as u32,
            )
        } else {
            RegDeleteKeyValueW(HKEY_CURRENT_USER, key.as_ptr(), name.as_ptr())
        }
    };
    if status == 0 {
        Ok(())
    } else {
        Err(io::Error::from_raw_os_error(status))
    }
}

pub fn enabled() -> io::Result<bool> {
    registered(RUN)
}

pub fn toggle() -> io::Result<()> {
    set(RUN, !enabled()?)
}

#[test]
fn round_trip() -> io::Result<()> {
    let key = format!(r"Software\DesktopCatTest-{}", std::process::id());
    assert!(!registered(&key)?);
    set(&key, true)?;
    let checked = registered(&key);
    set(&key, false)?;
    let unchecked = registered(&key);
    unsafe {
        RegDeleteKeyW(HKEY_CURRENT_USER, wide(&key).as_ptr());
    }
    assert!(checked?);
    assert!(!unchecked?);
    Ok(())
}
