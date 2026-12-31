use std::{
    ffi::CStr,
    path::{Path, PathBuf},
};

use ::base64::Engine as _;
use serde_json::Value;
use tauri::{AppHandle, Manager};

const MAX_PACKAGE_BYTES: usize = 1_000_000;
const MAX_ASSET_BYTES: usize = 8 * 1024 * 1024;
const MAX_BASE64_ASSET_BYTES: usize = ((MAX_ASSET_BYTES + 2) / 3) * 4;

type Interpret = unsafe extern "C" fn(
    *const u8,
    usize,
    *const u8,
    usize,
    *const u8,
    usize,
) -> *mut std::ffi::c_char;
type Release = unsafe extern "C" fn(*mut std::ffi::c_char);
type AbiVersion = unsafe extern "C" fn() -> u32;

struct DynamicLibrary(*mut std::ffi::c_void);

impl DynamicLibrary {
    fn open(path: &Path) -> Result<Self, String> {
        #[cfg(windows)]
        {
            use std::os::windows::ffi::OsStrExt;
            #[link(name = "kernel32")]
            extern "system" {
                fn LoadLibraryW(path: *const u16) -> *mut std::ffi::c_void;
            }
            let path: Vec<u16> = path.as_os_str().encode_wide().chain(Some(0)).collect();
            let handle = unsafe { LoadLibraryW(path.as_ptr()) };
            if handle.is_null() {
                return Err("Windows could not load the Maple-UI runtime library.".into());
            }
            Ok(Self(handle))
        }
        #[cfg(unix)]
        {
            use std::ffi::CString;
            use std::os::unix::ffi::OsStrExt;
            #[cfg_attr(target_os = "linux", link(name = "dl"))]
            extern "C" {
                fn dlopen(path: *const std::ffi::c_char, flags: i32) -> *mut std::ffi::c_void;
                fn dlerror() -> *const std::ffi::c_char;
            }
            let path = CString::new(path.as_os_str().as_bytes())
                .map_err(|_| "Maple-UI runtime library path contains a null byte.")?;
            let handle = unsafe { dlopen(path.as_ptr(), 2) };
            if handle.is_null() {
                let detail = unsafe { dlerror() };
                let detail = if detail.is_null() {
                    "unknown dynamic library error".into()
                } else {
                    unsafe { std::ffi::CStr::from_ptr(detail) }
                        .to_string_lossy()
                        .into_owned()
                };
                return Err(detail);
            }
            Ok(Self(handle))
        }
    }

    unsafe fn symbol(&self, name: &'static [u8]) -> Result<*mut std::ffi::c_void, String> {
        #[cfg(windows)]
        {
            #[link(name = "kernel32")]
            extern "system" {
                fn GetProcAddress(
                    module: *mut std::ffi::c_void,
                    name: *const u8,
                ) -> *mut std::ffi::c_void;
            }
            let symbol = GetProcAddress(self.0, name.as_ptr());
            if symbol.is_null() {
                Err("Maple-UI runtime API symbol is missing.".into())
            } else {
                Ok(symbol)
            }
        }
        #[cfg(unix)]
        {
            #[cfg_attr(target_os = "linux", link(name = "dl"))]
            extern "C" {
                fn dlsym(
                    handle: *mut std::ffi::c_void,
                    name: *const std::ffi::c_char,
                ) -> *mut std::ffi::c_void;
                fn dlerror() -> *const std::ffi::c_char;
            }
            let symbol = dlsym(self.0, name.as_ptr().cast());
            if symbol.is_null() {
                let detail = dlerror();
                let detail = if detail.is_null() {
                    "Maple-UI runtime API symbol is missing".into()
                } else {
                    std::ffi::CStr::from_ptr(detail)
                        .to_string_lossy()
                        .into_owned()
                };
                Err(detail)
            } else {
                Ok(symbol)
            }
        }
    }
}

impl Drop for DynamicLibrary {
    fn drop(&mut self) {
        #[cfg(windows)]
        {
            #[link(name = "kernel32")]
            extern "system" {
                fn FreeLibrary(module: *mut std::ffi::c_void) -> i32;
            }
            unsafe { FreeLibrary(self.0) };
        }
        #[cfg(unix)]
        {
            #[cfg_attr(target_os = "linux", link(name = "dl"))]
            extern "C" {
                fn dlclose(handle: *mut std::ffi::c_void) -> i32;
            }
            unsafe { dlclose(self.0) };
        }
    }
}

/// Passes verified immutable package bytes to Maple-UI's native package parser.
/// This runs once as a package is loaded, never from the render loop.
#[tauri::command]
pub async fn maple_interpret_cosmetic_runtime(
    app: AppHandle,
    package_json: String,
    model_base64: String,
    texture_base64: String,
) -> Result<Value, String> {
    if package_json.is_empty() || package_json.len() > MAX_PACKAGE_BYTES {
        return Err("The runtime package is too large or empty.".into());
    }
    let model = decode_asset(model_base64, "model")?;
    let texture = decode_asset(texture_base64, "texture")?;

    let resource_dir = app
        .path()
        .resource_dir()
        .map_err(|error| format!("Could not locate Maple Client resources: {error}"))?;
    tauri::async_runtime::spawn_blocking(move || {
        let library = runtime_library_path(&resource_dir)?;
        interpret_with_maple_ui(&library, package_json.as_bytes(), &model, &texture)
    })
    .await
    .map_err(|error| format!("Maple-UI runtime task failed: {error}"))?
}

fn runtime_library_path(resource_dir: &Path) -> Result<PathBuf, String> {
    if let Some(path) = std::env::var_os("MAPLE_UI_COSMETICS_LIBRARY") {
        return Ok(PathBuf::from(path));
    }
    #[cfg(target_os = "windows")]
    let name = "maple_ui_ffi.dll";
    #[cfg(target_os = "macos")]
    let name = "libmaple_ui_ffi.dylib";
    #[cfg(all(not(target_os = "windows"), not(target_os = "macos")))]
    let name = "libmaple_ui_ffi.so";
    let resource_path = resource_dir.join(name);
    if resource_path.is_file() {
        return Ok(resource_path);
    }
    let executable_path = std::env::current_exe()
        .ok()
        .and_then(|path| path.parent().map(|parent| parent.join(name)));
    Ok(executable_path
        .filter(|path| path.is_file())
        .unwrap_or(resource_path))
}

fn interpret_with_maple_ui(
    path: &Path,
    package: &[u8],
    model: &[u8],
    texture: &[u8],
) -> Result<Value, String> {
    let library = DynamicLibrary::open(path).map_err(|error| {
        format!(
            "Maple-UI runtime library is unavailable at {}: {error}",
            path.display()
        )
    })?;
    let abi_version: AbiVersion =
        unsafe { std::mem::transmute(library.symbol(b"maple_ui_cosmetic_runtime_abi_version\0")?) };
    if unsafe { abi_version() } != 1 {
        return Err("Maple-UI runtime ABI version is incompatible.".into());
    }
    let interpret: Interpret =
        unsafe { std::mem::transmute(library.symbol(b"maple_ui_cosmetic_runtime_interpret\0")?) };
    let release: Release =
        unsafe { std::mem::transmute(library.symbol(b"maple_ui_cosmetic_runtime_free\0")?) };
    let output = unsafe {
        interpret(
            package.as_ptr(),
            package.len(),
            model.as_ptr(),
            model.len(),
            texture.as_ptr(),
            texture.len(),
        )
    };
    if output.is_null() {
        return Err("Maple-UI could not read the runtime package bytes.".into());
    }
    let output_text = unsafe { CStr::from_ptr(output) }
        .to_string_lossy()
        .into_owned();
    unsafe { release(output) };
    let value: Value = serde_json::from_str(&output_text)
        .map_err(|error| format!("Maple-UI returned malformed runtime data: {error}"))?;
    if value.get("ok").and_then(Value::as_bool) != Some(true) {
        return Err(value
            .get("error")
            .and_then(Value::as_str)
            .unwrap_or("Maple-UI rejected the runtime package.")
            .to_owned());
    }
    Ok(value)
}

fn decode_asset(encoded: String, label: &str) -> Result<Vec<u8>, String> {
    if encoded.is_empty() || encoded.len() > MAX_BASE64_ASSET_BYTES {
        return Err(format!("The runtime {label} is too large or empty."));
    }
    let bytes = ::base64::engine::general_purpose::STANDARD
        .decode(encoded)
        .map_err(|_| format!("The runtime {label} transfer is malformed."))?;
    if bytes.is_empty() || bytes.len() > MAX_ASSET_BYTES {
        return Err(format!("The runtime {label} is too large or empty."));
    }
    Ok(bytes)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_bounded_asset_transfer_and_rejects_malformed_input() {
        assert_eq!(decode_asset("aGF0".into(), "model").unwrap(), b"hat");
        assert!(decode_asset("%%%".into(), "model").is_err());
        assert!(decode_asset(String::new(), "texture").is_err());
    }

    #[test]
    #[ignore = "requires a locally built Maple-UI FFI library; run explicitly with MAPLE_UI_COSMETICS_LIBRARY set"]
    fn maple_ui_runtime_library_reads_the_real_hat_package_fixture() {
        let library = PathBuf::from(
            std::env::var("MAPLE_UI_COSMETICS_LIBRARY").expect("set the Maple-UI FFI library path"),
        );
        let parsed = interpret_with_maple_ui(
            &library,
            include_bytes!("../../tests/fixtures/cosmetics/hat.package.json"),
            include_bytes!("../../tests/fixtures/cosmetics/hat.maple-model-v1.json"),
            include_bytes!("../../tests/fixtures/cosmetics/hat-runtime.png"),
        )
        .unwrap();
        assert_eq!(parsed["cosmeticId"], "fixture-hat");
        assert_eq!(parsed["parts"].as_array().unwrap().len(), 1);
        assert_eq!(parsed["texture"]["width"], 32);
        assert!(parsed["preserved"]["outliner"].is_array());

        let mut corrupted: Value = serde_json::from_slice(include_bytes!(
            "../../tests/fixtures/cosmetics/hat.package.json"
        ))
        .unwrap();
        corrupted["assets"]["model"]["sha256"] = Value::String("b".repeat(64));
        let error = interpret_with_maple_ui(
            &library,
            &serde_json::to_vec(&corrupted).unwrap(),
            include_bytes!("../../tests/fixtures/cosmetics/hat.maple-model-v1.json"),
            include_bytes!("../../tests/fixtures/cosmetics/hat-runtime.png"),
        )
        .unwrap_err();
        assert!(error.contains("hash does not match"));
    }
}
