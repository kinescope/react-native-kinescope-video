require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

# Version of https://github.com/kinescope/ios-kinescope-player this package is built against.
# The SDK is not on CocoaPods Trunk: the app Podfile pulls it by git tag, see README.
KINESCOPE_IOS_SDK_VERSION = "1.0.5"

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

  s.dependency "KinescopeSDK", KINESCOPE_IOS_SDK_VERSION

  install_modules_dependencies(s)

  # Unit tests of the pure Swift logic: `pod 'ReactNativeKinescopeVideo', :testspecs => ['Tests']`.
  s.test_spec "Tests" do |test_spec|
    test_spec.source_files = "ios/Tests/**/*.swift"
  end
end
