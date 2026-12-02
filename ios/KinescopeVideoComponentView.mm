#import "KinescopeVideoComponentView.h"

#import <React/RCTConversions.h>

#import <react/renderer/components/KinescopeVideoViewSpec/ComponentDescriptors.h>
#import <react/renderer/components/KinescopeVideoViewSpec/EventEmitters.h>
#import <react/renderer/components/KinescopeVideoViewSpec/Props.h>
#import <react/renderer/components/KinescopeVideoViewSpec/RCTComponentViewHelpers.h>

#if __has_include("ReactNativeKinescopeVideo-Swift.h")
#import "ReactNativeKinescopeVideo-Swift.h"
#else
#import <ReactNativeKinescopeVideo/ReactNativeKinescopeVideo-Swift.h>
#endif

using namespace facebook::react;

@interface KinescopeVideoComponentView () <RCTKinescopeVideoViewViewProtocol, KinescopeVideoViewImplDelegate>
@end

static NSString *KSString(const std::string &value)
{
  return [NSString stringWithUTF8String:value.c_str()] ?: @"";
}

static std::string KSStdString(id value)
{
  return [value isKindOfClass:[NSString class]] ? std::string([(NSString *)value UTF8String]) : std::string();
}

static double KSDouble(id value)
{
  return [value isKindOfClass:[NSNumber class]] ? [(NSNumber *)value doubleValue] : 0;
}

static bool KSBool(id value)
{
  return [value isKindOfClass:[NSNumber class]] ? [(NSNumber *)value boolValue] : false;
}

static std::vector<std::string> KSStringVector(id value)
{
  std::vector<std::string> result;
  if ([value isKindOfClass:[NSArray class]]) {
    for (id item in (NSArray *)value) {
      if ([item isKindOfClass:[NSString class]]) {
        result.push_back(std::string([(NSString *)item UTF8String]));
      }
    }
  }
  return result;
}

@implementation KinescopeVideoComponentView {
  KinescopeVideoViewImpl *_impl;
  BOOL _needsCommit;
  /// Events sent before Fabric set the event emitter of a new view.
  NSMutableArray<NSArray *> *_pendingEvents;
}

+ (ComponentDescriptorProvider)componentDescriptorProvider
{
  return concreteComponentDescriptorProvider<KinescopeVideoViewComponentDescriptor>();
}

// A player owns network sessions and an AVPlayer: never hand it to another video.
+ (BOOL)shouldBeRecycled
{
  return NO;
}

- (instancetype)initWithFrame:(CGRect)frame
{
  if (self = [super initWithFrame:frame]) {
    static const auto defaultProps = std::make_shared<const KinescopeVideoViewProps>();
    _props = defaultProps;

    _impl = [[KinescopeVideoViewImpl alloc] initWithFrame:frame];
    _impl.delegate = self;
    self.contentView = _impl;
  }
  return self;
}

- (void)dealloc
{
  [_impl destroy];
}

- (void)prepareForRecycle
{
  [super prepareForRecycle];
  [_impl destroy];
}

- (void)updateProps:(Props::Shared const &)props oldProps:(Props::Shared const &)oldProps
{
  const auto &newProps = *std::static_pointer_cast<KinescopeVideoViewProps const>(props);

  _impl.videoId = KSString(newProps.videoId);
  _impl.drmAuthToken = KSString(newProps.drmAuthToken);
  _impl.referer = KSString(newProps.referer);
  _impl.externalId = KSString(newProps.externalId);
  _impl.paused = newProps.paused;
  _impl.muted = newProps.muted;
  _impl.volume = newProps.volume;
  _impl.rate = newProps.rate;
  _impl.repeatVideo = newProps.repeat;
  _impl.quality = KSString(newProps.quality);
  _impl.textTrack = KSString(newProps.textTrack);
  _impl.startTime = newProps.startTime;
  _impl.preload = KSString(newProps.preload);
  _impl.controls = newProps.controls;
  _impl.showFullscreenButton = newProps.showFullscreenButton;
  _impl.pictureInPicture = newProps.pictureInPicture;
  _impl.accentColor = newProps.accentColor ? RCTUIColorFromSharedColor(newProps.accentColor) : nil;
  _impl.doNotTrack = newProps.doNotTrack;
  _impl.autopause = newProps.autopause;
  _impl.playInBackground = newProps.playInBackground;
  _impl.progressUpdateInterval = newProps.progressUpdateInterval;
  _impl.offline = newProps.offline;
  _impl.background = newProps.background;
  _impl.autofocus = newProps.autofocus;
  _impl.showHeader = newProps.showHeader;
  _impl.transparent = newProps.transparent;
  _impl.showDefaultPoster = newProps.showDefaultPoster;
  _impl.resizeMode = KSString(newProps.resizeMode);
  _impl.showPlaybackRate = newProps.showPlaybackRate;
  _impl.showSettingsButton = newProps.showSettingsButton;
  _impl.showSeekBar = newProps.showSeekBar;
  _impl.showDuration = newProps.showDuration;
  _impl.showPlayPauseButton = newProps.showPlayPauseButton;
  _impl.showChaptersButton = newProps.showChaptersButton;
  _impl.showSubtitlesButton = newProps.showSubtitlesButton;
  _impl.showAttachments = newProps.showAttachments;
  _impl.keepScreenOn = newProps.keepScreenOn;
  _impl.showLiveAwaitingCover = newProps.showLiveAwaitingCover;
  _impl.defaultPosterUri = KSString(newProps.defaultPosterUri);
  _impl.liveAwaitingCoverUri = KSString(newProps.liveAwaitingCoverUri);
  _impl.fullscreenOnRotate = newProps.fullscreenOnRotate;
  _impl.keyboardShortcuts = newProps.keyboardShortcuts;
  _impl.airPlay = newProps.airPlay;
  _impl.nowPlaying = newProps.nowPlaying;
  _impl.maxVideoHeight = newProps.maxVideoHeight;
  _impl.audioTrack = newProps.audioTrack;
  _impl.playlistItemId = KSString(newProps.playlistItemId);

  NSMutableArray<NSDictionary *> *playlist = [NSMutableArray new];
  for (const auto &item : newProps.playlist) {
    [playlist addObject:@{
      @"id" : KSString(item.id),
      @"title" : KSString(item.title),
      @"duration" : @(item.duration),
      @"posterUrl" : KSString(item.posterUrl),
      @"shareUrl" : KSString(item.shareUrl),
    }];
  }
  _impl.playlist = playlist;

  NSMutableArray<NSDictionary *> *buttons = [NSMutableArray new];
  for (const auto &button : newProps.customButtons) {
    [buttons addObject:@{@"id" : KSString(button.id), @"iosIcon" : KSString(button.iosIcon)}];
  }
  _impl.customButtons = buttons;

  [super updateProps:props oldProps:oldProps];
  _needsCommit = YES;
}

// On mount Fabric sets the props before the event emitter: the player starts once both are
// there, so its first events (onLoadStart, NOT_DOWNLOADED) reach JS.
- (void)finalizeUpdates:(RNComponentViewUpdateMask)updateMask
{
  [super finalizeUpdates:updateMask];
  if (_needsCommit) {
    _needsCommit = NO;
    [_impl commitChanges];
  }
}

- (void)updateEventEmitter:(const EventEmitter::Shared &)eventEmitter
{
  [super updateEventEmitter:eventEmitter];
  NSArray<NSArray *> *pending = _pendingEvents;
  _pendingEvents = nil;
  for (NSArray *item in pending) {
    [self kinescopeVideoView:_impl didEmit:item[0] payload:item[1]];
  }
}

#pragma mark - Commands

- (void)handleCommand:(const NSString *)commandName args:(const NSArray *)args
{
  RCTKinescopeVideoViewHandleCommand(self, commandName, args);
}

- (void)play
{
  [_impl play];
}

- (void)pause
{
  [_impl pause];
}

- (void)seek:(double)time
{
  [_impl seekTo:time];
}

- (void)seekBy:(double)offset
{
  [_impl seekBy:offset];
}

- (void)enterFullscreen
{
  [_impl enterFullscreen];
}

- (void)exitFullscreen
{
  [_impl exitFullscreen];
}

#pragma mark - Events

- (void)kinescopeVideoView:(KinescopeVideoViewImpl *)view
                   didEmit:(NSString *)event
                   payload:(NSDictionary<NSString *, id> *)payload
{
  if (!_eventEmitter) {
    if (!_pendingEvents) {
      _pendingEvents = [NSMutableArray new];
    }
    [_pendingEvents addObject:@[ event, payload ?: @{} ]];
    return;
  }
  auto emitter = std::static_pointer_cast<const KinescopeVideoViewEventEmitter>(_eventEmitter);

  if ([event isEqualToString:@"onLoadStart"]) {
    emitter->onLoadStart({});
  } else if ([event isEqualToString:@"onLoad"]) {
    emitter->onLoad({
        .duration = KSDouble(payload[@"duration"]),
        .currentTime = KSDouble(payload[@"currentTime"]),
        .naturalWidth = KSDouble(payload[@"naturalWidth"]),
        .naturalHeight = KSDouble(payload[@"naturalHeight"]),
        .qualities = KSStringVector(payload[@"qualities"]),
        .subtitles = KSStringVector(payload[@"subtitles"]),
        .audioTracks = KSStringVector(payload[@"audioTracks"]),
    });
  } else if ([event isEqualToString:@"onProgress"]) {
    emitter->onProgress({
        .currentTime = KSDouble(payload[@"currentTime"]),
        .playableDuration = KSDouble(payload[@"playableDuration"]),
        .seekableDuration = KSDouble(payload[@"seekableDuration"]),
    });
  } else if ([event isEqualToString:@"onSeek"]) {
    emitter->onSeek({
        .currentTime = KSDouble(payload[@"currentTime"]),
        .seekTime = KSDouble(payload[@"seekTime"]),
    });
  } else if ([event isEqualToString:@"onEnd"]) {
    emitter->onEnd({});
  } else if ([event isEqualToString:@"onError"]) {
    emitter->onError({
        .message = KSStdString(payload[@"message"]),
        .code = KSStdString(payload[@"code"]),
    });
  } else if ([event isEqualToString:@"onBuffer"]) {
    emitter->onBuffer({.isBuffering = KSBool(payload[@"isBuffering"])});
  } else if ([event isEqualToString:@"onPlaybackStateChanged"]) {
    emitter->onPlaybackStateChanged({.isPlaying = KSBool(payload[@"isPlaying"])});
  } else if ([event isEqualToString:@"onQualityChange"]) {
    emitter->onQualityChange({.quality = KSStdString(payload[@"quality"])});
  } else if ([event isEqualToString:@"onFullscreenChange"]) {
    emitter->onFullscreenChange({.isFullscreen = KSBool(payload[@"isFullscreen"])});
  } else if ([event isEqualToString:@"onPlaylistItemSelect"]) {
    emitter->onPlaylistItemSelect({.id = KSStdString(payload[@"id"])});
  } else if ([event isEqualToString:@"onCustomButtonPress"]) {
    emitter->onCustomButtonPress({.id = KSStdString(payload[@"id"])});
  } else if ([event isEqualToString:@"onPictureInPictureChange"]) {
    emitter->onPictureInPictureChange({.isActive = KSBool(payload[@"isActive"])});
  }
}

@end

Class<RCTComponentViewProtocol> KinescopeVideoViewCls(void)
{
  return KinescopeVideoComponentView.class;
}
