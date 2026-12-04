require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

# Version of https://github.com/kinescope/ios-kinescope-player this package is built against.
# Local variables, not constants: CocoaPods evaluates a podspec more than once.
kinescope_ios_sdk_version = "1.0.6"

# React Native 0.87+ attaches the SDK to this pod as a Swift package (spm_dependency), and the app
# Podfile needs nothing. Older versions link a static pod with a Swift package wrongly (duplicate
# module maps on Xcode 26.3), so there the app Podfile adds the KinescopeSDK pod by git tag, see README.
kinescope_sdk_via_spm = defined?(spm_dependency) && begin
  package_json = Pod::Executable.execute_command("node", ["-p",
    "require.resolve('react-native/package.json', {paths: [process.argv[1]]})", __dir__]).strip
  Gem::Version.new(JSON.parse(File.read(package_json))["version"]).release >= Gem::Version.new("0.87.0")
rescue StandardError => e
  Pod::UI.warn "ReactNativeKinescopeVideo: cannot read the React Native version (#{e.message}), " \
    "so KinescopeSDK is expected as a pod in the app Podfile"
  false
end

Pod::Spec.new do |s|
  s.name         = "ReactNativeKinescopeVideo"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.homepage     = package["homepage"]
  s.license      = package["license"]
  s.authors      = package["author"]

  s.platforms    = { :ios => "15.1" }
  s.source       = { :git => "https://github.com/kinescope/react-native-kinescope-video.git", :tag => "v#{s.version}" }

  s.source_files = "ios/**/*.{h,m,mm,swift}"
  s.exclude_files = "ios/Tests/**/*"
  s.private_header_files = "ios/**/*.h"
  s.swift_version = "5.0"
  s.pod_target_xcconfig = { "DEFINES_MODULE" => "YES" }

  if kinescope_sdk_via_spm
    # Pods are static libraries by default: the static product links into them, the dynamic
    # `KinescopeSDK` would be neither linked nor embedded by the app.
    spm_dependency(s,
      url: "https://github.com/kinescope/ios-kinescope-player.git",
      requirement: { kind: "exactVersion", version: kinescope_ios_sdk_version },
      products: ["KinescopeSDKStatic"])
  else
    s.dependency "KinescopeSDK", kinescope_ios_sdk_version
  end

  install_modules_dependencies(s)

  # Unit tests of the pure Swift logic: `pod 'ReactNativeKinescopeVideo', :testspecs => ['Tests']`.
  s.test_spec "Tests" do |test_spec|
    test_spec.source_files = "ios/Tests/**/*.swift"
  end
end
