#import "KinescopeModule.h"

#if __has_include("ReactNativeKinescopeVideo-Swift.h")
#import "ReactNativeKinescopeVideo-Swift.h"
#else
#import <ReactNativeKinescopeVideo/ReactNativeKinescopeVideo-Swift.h>
#endif

@implementation KinescopeModule

RCT_EXPORT_MODULE(KinescopeModule)

+ (BOOL)requiresMainQueueSetup
{
  return YES;
}

- (dispatch_queue_t)methodQueue
{
  return dispatch_get_main_queue();
}

- (instancetype)init
{
  if (self = [super init]) {
    __weak KinescopeModule *weakSelf = self;
    KinescopeModuleImpl *impl = KinescopeModuleImpl.shared;
    impl.onDownloadChange = ^(NSDictionary<NSString *, id> *payload) {
      [weakSelf emitOnDownloadChange:payload];
    };
    impl.onAnalyticsEvent = ^(NSDictionary<NSString *, id> *payload) {
      [weakSelf emitOnAnalyticsEvent:payload];
    };
    dispatch_async(dispatch_get_main_queue(), ^{
      [impl start];
    });
  }
  return self;
}

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeKinescopeModuleSpecJSI>(params);
}

- (facebook::react::ModuleConstants<JS::NativeKinescopeModule::Constants>)constantsToExport
{
  return [self getConstants];
}

- (facebook::react::ModuleConstants<JS::NativeKinescopeModule::Constants>)getConstants
{
  return facebook::react::typedConstants<JS::NativeKinescopeModule::Constants>({
      .sdkVersion = KinescopeModuleImpl.sdkVersion,
      .platformSdk = @"ios-kinescope-player",
      .userAgent = KinescopeModuleImpl.userAgent,
  });
}

#pragma mark - Configuration

- (void)configure:(JS::NativeKinescopeModule::NativeConfig &)config
{
  [KinescopeModuleImpl.shared configureWithReferer:config.referer() ?: @""
                                          endpoint:config.endpoint() ?: @""];
}

- (void)setLoggingEnabled:(BOOL)enabled
{
  [KinescopeModuleImpl.shared setLoggingEnabled:enabled];
}

- (void)setAnalyticsEnabled:(BOOL)enabled
{
  [KinescopeModuleImpl.shared setAnalyticsEnabled:enabled];
}

#pragma mark - Downloads

- (void)getDownloadQualities:(NSString *)videoId
                drmAuthToken:(NSString *)drmAuthToken
                     resolve:(RCTPromiseResolveBlock)resolve
                      reject:(RCTPromiseRejectBlock)reject
{
  [KinescopeModuleImpl.shared getDownloadQualitiesWithVideoId:videoId
                                                 drmAuthToken:drmAuthToken
                                                      resolve:^(id result) { resolve(result); }
                                                       reject:^(NSString *code, NSString *message, NSError *error) {
                                                         reject(code, message, error);
                                                       }];
}

- (void)startDownload:(NSString *)videoId
              options:(JS::NativeKinescopeModule::NativeDownloadOptions &)options
              resolve:(RCTPromiseResolveBlock)resolve
               reject:(RCTPromiseRejectBlock)reject
{
  [KinescopeModuleImpl.shared startDownloadWithVideoId:videoId
                                                height:options.height()
                                          drmAuthToken:options.drmAuthToken() ?: @""
                                               resolve:^(id result) { resolve(result); }
                                                reject:^(NSString *code, NSString *message, NSError *error) {
                                                  reject(code, message, error);
                                                }];
}

- (void)pauseDownload:(NSString *)videoId resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [KinescopeModuleImpl.shared pauseDownloadWithVideoId:videoId];
  resolve(nil);
}

- (void)resumeDownload:(NSString *)videoId resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [KinescopeModuleImpl.shared resumeDownloadWithVideoId:videoId];
  resolve(nil);
}

- (void)removeDownload:(NSString *)videoId resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  resolve(@([KinescopeModuleImpl.shared removeDownloadWithVideoId:videoId]));
}

- (void)removeAllDownloads:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [KinescopeModuleImpl.shared removeAllDownloads];
  resolve(nil);
}

- (void)getDownloads:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  resolve([KinescopeModuleImpl.shared getDownloads]);
}

@end
