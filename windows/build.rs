use std::path::Path;

fn main() {
    let icon_rel = if Path::new("../assets/AppIcon.ico").exists() {
        "../assets/AppIcon.ico"
    } else {
        "assets/AppIcon.ico"
    };

    println!("cargo:rerun-if-changed={icon_rel}");
    println!("cargo:rerun-if-changed=ui/index.html");
    println!("cargo:rerun-if-changed=ui/styles.css");
    println!("cargo:rerun-if-changed=ui/icons50.js");
    println!("cargo:rerun-if-changed=ui/neural_depth.js");
    println!("cargo:rerun-if-changed=ui/recorder.js");
    println!("cargo:rerun-if-changed=ui/managers.js");
    println!("cargo:rerun-if-changed=ui/i18n.js");
    println!("cargo:rerun-if-changed=ui/shaders.js");
    println!("cargo:rerun-if-changed=ui/viewport.js");
    println!("cargo:rerun-if-changed=ui/guide.js");
    println!("cargo:rerun-if-changed=ui/walkthrough.js");
    println!("cargo:rerun-if-changed=ui/app.js");
    println!("cargo:rerun-if-changed=build.rs");

    #[cfg(target_os = "windows")]
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let pkg_ver = env!("CARGO_PKG_VERSION");
        let clean_ver = pkg_ver.trim().trim_start_matches('v').trim_start_matches('V');
        let win_ver = if clean_ver.split('.').count() == 3 {
            format!("{clean_ver}.0")
        } else {
            clean_ver.to_string()
        };

        let mut res = winres::WindowsResource::new();
        if Path::new(icon_rel).exists() {
            res.set_icon(icon_rel);
        }
        res.set("ProductName", "STORM DS");
        res.set("FileDescription", "STORM DS");
        res.set("OriginalFilename", "STORM DS.exe");
        res.set("CompanyName", "STORM TEAM");
        res.set("ProductVersion", clean_ver);
        res.set("FileVersion", &win_ver);

        let manifest_name = "STORM DS"
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() { c } else { '.' })
            .collect::<String>();

        let manifest = format!(
            r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0">
  <assemblyIdentity version="{win_ver}" processorArchitecture="*" name="{manifest_name}.App" type="win32"/>
  <description>STORM DS</description>
  <dependency>
    <dependentAssembly>
      <assemblyIdentity type="win32" name="Microsoft.Windows.Common-Controls" version="6.0.0.0" processorArchitecture="*" publicKeyToken="6595b64144ccf1df" language="*"/>
    </dependentAssembly>
  </dependency>
  <application xmlns="urn:schemas-microsoft-com:asm.v3">
    <windowsSettings>
      <dpiAwareness xmlns="http://schemas.microsoft.com/SMI/2016/WindowsSettings">PerMonitorV2</dpiAwareness>
      <dpiAware xmlns="http://schemas.microsoft.com/SMI/2005/WindowsSettings">true/pm</dpiAware>
      <ws2:longPathAware xmlns:ws2="http://schemas.microsoft.com/SMI/2016/WindowsSettings">true</ws2:longPathAware>
    </windowsSettings>
  </application>
  <trustInfo xmlns="urn:schemas-microsoft-com:asm.v3">
    <security>
      <requestedPrivileges>
        <requestedExecutionLevel level="asInvoker" uiAccess="false"/>
      </requestedPrivileges>
    </security>
  </trustInfo>
</assembly>"#
        );
        res.set_manifest(&manifest);
        if let Err(e) = res.compile() {
            println!("cargo:warning=Failed to compile Windows resources: {e}");
            std::process::exit(1);
        }
    }
}
