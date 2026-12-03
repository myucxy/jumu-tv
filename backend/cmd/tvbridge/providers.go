package main

import (
	"context"
	"encoding/hex"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"douyin/internal/bili"
	"douyin/internal/dy"
	"douyin/internal/hg"
	"douyin/internal/media"
	"douyin/internal/rr"
	"douyin/internal/tiktok"
	"douyin/internal/yt"
)

type providers struct {
	bilibili      *bili.Client
	tiktok        *tiktok.Client
	hongguo       *hg.Client
	renren        *rr.Client
	youtube       *yt.Client
	releaseStream func()
	tiktokProxy   string
	youtubeProxy  string
	tiktokVideos  map[string]dy.Video
}

type card struct {
	ID       string            `json:"ID"`
	Desc     string            `json:"Desc"`
	Author   string            `json:"Author"`
	Cover    string            `json:"Cover"`
	PlayURL  string            `json:"PlayURL,omitempty"`
	AudioURL string            `json:"AudioURL,omitempty"`
	Mime     string            `json:"Mime,omitempty"`
	Local    bool              `json:"Local,omitempty"`
	Headers  map[string]string `json:"Headers,omitempty"`
	Duration time.Duration     `json:"Duration,omitempty"`
}

func biliCards(videos []bili.Video) []card {
	result := make([]card, 0, len(videos))
	for _, video := range videos {
		result = append(result, card{ID: video.BVID, Desc: video.Title, Author: video.Owner.Name, Cover: video.Cover, Duration: video.Duration})
	}
	return result
}

func hongguoCards(series []hg.Series) []card {
	result := make([]card, 0, len(series))
	for _, item := range series {
		result = append(result, card{ID: item.ID, Desc: item.Title, Author: item.DisplayStatus(), Cover: item.CoverURL})
	}
	return result
}

func renrenCards(dramas []rr.Drama) []card {
	result := make([]card, 0, len(dramas))
	for _, item := range dramas {
		result = append(result, card{ID: item.ID, Desc: item.Title, Author: item.DramaTypeLabel(), Cover: rr.NormalizeImageURL(item.CoverURL, true)})
	}
	return result
}

func (p *providers) exposeStream(source string, config media.StreamOptions, live bool) (card, error) {
	if p.releaseStream != nil {
		p.releaseStream()
		p.releaseStream = nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), 4*time.Hour)
	address, release, err := media.ExposeProxy(ctx, source, config, !live)
	if err != nil {
		cancel()
		return card{}, err
	}
	p.releaseStream = func() { release(); cancel() }
	result := card{PlayURL: address, Local: true}
	if config.SABR != nil || strings.Contains(address, ".m3u8") {
		result.Mime = "application/x-mpegURL"
	}
	return result, nil
}

func (p *providers) handle(req request) (any, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	dir := os.Getenv("XDG_CONFIG_HOME")
	switch req.Mode {
	case "bilibili":
		if p.bilibili == nil {
			p.bilibili = bili.New(bili.Config{ProfileDir: filepath.Join(dir, "bilibili"), Direct: true, PreferH264: true})
		}
		return p.bilibiliRequest(ctx, req)
	case "tiktok":
		if p.tiktok == nil {
			client, err := tiktok.New()
			if err != nil {
				return nil, err
			}
			p.tiktok = client
		}
		if p.tiktokProxy != req.Proxy {
			if err := p.tiktok.SetProxy(req.Proxy); err != nil {
				return nil, errors.New("海外代理地址无效")
			}
			p.tiktokProxy = req.Proxy
		}
		return p.tiktokRequest(req)
	case "hongguo":
		if p.hongguo == nil {
			client, err := hg.New(hg.Config{ProfileDir: filepath.Join(dir, "hongguo"), Direct: true})
			if err != nil {
				return nil, err
			}
			p.hongguo = client
		}
		return p.hongguoRequest(ctx, req)
	case "renren":
		if p.renren == nil {
			p.renren = rr.New(rr.Config{ProfileDir: filepath.Join(dir, "renren"), Direct: true})
		}
		return p.renrenRequest(ctx, req)
	case "youtube":
		if p.youtube == nil {
			p.youtube = yt.New(yt.Config{ProfileDir: filepath.Join(dir, "youtube"), PreferH264: true})
		}
		if p.youtubeProxy != req.Proxy {
			if err := p.youtube.SetProxy(req.Proxy); err != nil {
				return nil, errors.New("海外代理地址无效")
			}
			p.youtubeProxy = req.Proxy
		}
		return p.youtubeRequest(ctx, req)
	default:
		return nil, errors.New("未知的平台")
	}
}

func (p *providers) bilibiliRequest(ctx context.Context, req request) (any, error) {
	switch req.Method {
	case "recommend":
		videos, err := p.bilibili.Recommend(ctx, req.Page+1)
		return biliCards(videos), err
	case "ranking":
		videos, err := p.bilibili.Ranking(ctx, 0)
		return biliCards(videos), err
	case "dynamic":
		result, err := p.bilibili.DynamicVideos(ctx, "")
		return biliCards(result.Items), err
	case "bangumi":
		seasons, _, err := p.bilibili.PGCIndex(ctx, 1, req.Page+1)
		result := make([]card, 0, len(seasons))
		for _, season := range seasons {
			result = append(result, card{ID: strconv.FormatInt(season.SeasonID, 10), Desc: season.Title, Author: season.IndexShow, Cover: season.Cover})
		}
		return result, err
	case "episodes":
		seasonID, err := strconv.ParseInt(req.Value, 10, 64)
		if err != nil || seasonID < 1 {
			return nil, errors.New("无效的番剧编号")
		}
		season, err := p.bilibili.PGCSeasonDetail(ctx, seasonID, 0)
		result := make([]card, 0, len(season.Episodes))
		for _, episode := range season.Episodes {
			if episode.EPID < 1 || episode.CID < 1 {
				continue
			}
			title := episode.Title
			if episode.LongTitle != "" {
				title += " · " + episode.LongTitle
			}
			result = append(result, card{ID: fmt.Sprintf("pgc/%d/%d", episode.EPID, episode.CID), Desc: title, Author: episode.Badge, Cover: episode.Cover, Duration: episode.Duration})
		}
		return result, err
	case "auth":
		return p.bilibili.LoggedIn(), nil
	case "qr":
		return p.bilibili.QRGenerate(ctx)
	case "qrstatus":
		return p.bilibili.QRPoll(ctx, req.Value)
	case "signout":
		return true, p.bilibili.Logout(ctx)
	case "live":
		rooms, _, err := p.bilibili.LiveRecommend(ctx, req.Page+1)
		if err != nil {
			return nil, err
		}
		result := make([]card, 0, len(rooms))
		for _, room := range rooms {
			result = append(result, card{ID: "live/" + strconv.FormatInt(room.RoomID, 10), Desc: room.Title, Author: room.UName, Cover: room.Cover})
		}
		return result, nil
	case "comments":
		aid, err := strconv.ParseInt(req.Value, 10, 64)
		if err != nil || aid < 1 {
			return nil, errors.New("无效的视频编号")
		}
		var result bili.CommentPage
		cursor := ""
		for index := 0; index <= req.Page; index++ {
			result, err = p.bilibili.Comments(ctx, aid, cursor, 3)
			if err != nil {
				return nil, err
			}
			if index < req.Page && (!result.HasMore || result.NextOffset == "" || result.NextOffset == cursor) {
				return []bili.Comment{}, nil
			}
			cursor = result.NextOffset
		}
		return result.Items, nil
	case "play":
		if tail, pgc := strings.CutPrefix(req.Value, "pgc/"); pgc {
			ep, rawCID, found := strings.Cut(tail, "/")
			epID, err := strconv.ParseInt(ep, 10, 64)
			cid, cidErr := strconv.ParseInt(rawCID, 10, 64)
			if !found || err != nil || cidErr != nil || epID < 1 || cid < 1 {
				return nil, errors.New("无效的番剧分集")
			}
			playback, err := p.bilibili.PGCPlayURL(ctx, epID, cid, 0)
			return biliPlayback(req.Value, playback), err
		}
		bvid, rawCID, found := strings.Cut(req.Value, "/")
		cid, err := strconv.ParseInt(rawCID, 10, 64)
		if found && err == nil && cid > 0 && bvid == "live" {
			playback, err := p.bilibili.LivePlayURL(ctx, cid, 0)
			if err != nil {
				return nil, err
			}
			if len(playback.URLs) == 0 {
				return nil, errors.New("直播间没有可用的播放地址")
			}
			return card{ID: req.Value, PlayURL: playback.URLs[0], Headers: playback.MediaHeaders}, nil
		}
		if !found || err != nil || cid < 1 || len(bvid) != 12 || !strings.HasPrefix(bvid, "BV") {
			return nil, errors.New("无效的分集编号")
		}
		playback, err := p.bilibili.PlayURL(ctx, bvid, cid, 0)
		if err != nil {
			return nil, err
		}
		return biliPlayback(req.Value, playback), nil
	default:
		return nil, errors.New("该平台不支持此操作")
	}
}

func biliPlayback(id string, playback bili.Playback) card {
	result := card{ID: id, PlayURL: playback.URL, Headers: playback.MediaHeaders}
	if playback.DASH != nil && len(playback.DASH.Video.URLs) > 0 && playback.DASH.Audio != nil && len(playback.DASH.Audio.URLs) > 0 {
		result.PlayURL = playback.DASH.Video.URLs[0]
		result.AudioURL = playback.DASH.Audio.URLs[0]
	} else if result.PlayURL == "" {
		result.PlayURL = playback.DurlURL
	}
	return result
}

func (p *providers) tiktokRequest(req request) (any, error) {
	switch req.Method {
	case "feed":
		videos, err := p.tiktok.Feed()
		return p.cacheTikTok(videos), err
	case "search":
		videos, err := page(p.tiktok.Search(req.Value), req.Page)
		return p.cacheTikTok(videos), err
	case "live":
		videos, err := page(p.tiktok.LiveRooms(), req.Page)
		return p.cacheTikTok(videos), err
	case "play":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的视频编号")
		}
		video, found := p.tiktokVideos[req.Value]
		if !found {
			var err error
			video, err = p.tiktok.Video(req.Value)
			if err != nil {
				return nil, err
			}
		}
		stream := video.PlayURL
		live := video.Live != nil
		if live {
			stream = video.Live.H264HLS
			if stream == "" {
				stream = video.Live.HLS
			}
		}
		if stream == "" {
			return nil, errors.New("平台没有提供播放地址")
		}
		return p.exposeStream(stream, media.StreamOptions{Headers: p.tiktok.MediaHeaders(video), Client: p.tiktok.MediaClient()}, live)
	case "detail":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的视频编号")
		}
		return p.tiktok.Video(req.Value)
	case "comments":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的视频编号")
		}
		return page(p.tiktok.Comments(req.Value), req.Page)
	default:
		return nil, errors.New("该平台不支持此操作")
	}
}

func (p *providers) cacheTikTok(videos []dy.Video) []dy.Video {
	if p.tiktokVideos == nil || len(p.tiktokVideos) > 120 {
		p.tiktokVideos = make(map[string]dy.Video)
	}
	for _, video := range videos {
		p.tiktokVideos[video.ID] = video
	}
	return videos
}

func (p *providers) hongguoRequest(ctx context.Context, req request) (any, error) {
	switch req.Method {
	case "feed", "search":
		var result hg.Page[hg.Series]
		var err error
		if req.Method == "search" {
			result, err = p.hongguo.Search(ctx, req.Value, "", nil)
		} else {
			channel := req.Value
			if channel != "真人剧" && channel != "漫剧" {
				channel = "推荐"
			}
			result, err = p.hongguo.Discover(ctx, channel, "")
		}
		if err != nil {
			return nil, err
		}
		return hongguoCards(result.Items), nil
	case "ranking":
		result, err := p.hongguo.ShortRank(ctx, "", "", "")
		cards := make([]card, 0, len(result.Items))
		for _, item := range result.Items {
			cards = append(cards, card{ID: item.SeriesID, Desc: item.Title, Author: fmt.Sprintf("第 %d 名 · %s", item.Position, item.Score), Cover: item.CoverURL})
		}
		return cards, err
	case "new":
		result, err := p.hongguo.NewReleases(ctx, "", "")
		return hongguoCards(result.Items), err
	case "episodes":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的剧集编号")
		}
		episodes, err := p.hongguo.ListEpisodes(ctx, req.Value)
		if err != nil {
			return nil, err
		}
		cards := make([]card, 0, len(episodes))
		for _, item := range episodes {
			title := fmt.Sprintf("第 %d 集", item.Index)
			if item.Title != "" {
				title += " · " + item.Title
			}
			cards = append(cards, card{ID: item.ID, Desc: title, Cover: item.CoverURL})
		}
		return cards, nil
	case "play":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的分集编号")
		}
		playback, err := p.hongguo.ResolvePlayback(ctx, req.Value)
		if err != nil {
			return nil, err
		}
		for _, stream := range hg.OrderedStreams(playback, "", true) {
			if stream.URL == "" || stream.Dash {
				continue
			}
			if !stream.Protected && !playback.Protected && playback.KeyHex == "" {
				return card{ID: req.Value, PlayURL: stream.URL}, nil
			}
			key, err := hex.DecodeString(playback.KeyHex)
			if err == nil && len(key) == 16 && !stream.HLS {
				return p.exposeStream(stream.URL, media.StreamOptions{Client: p.hongguo.MediaClient(), DecryptKey: key}, false)
			}
		}
		return nil, errors.New("平台只返回了受保护或暂不支持的媒体格式")
	default:
		return nil, errors.New("该平台不支持此操作")
	}
}

func (p *providers) renrenRequest(ctx context.Context, req request) (any, error) {
	switch req.Method {
	case "feed", "search":
		var dramas []rr.Drama
		if req.Method == "search" {
			result, err := p.renren.Search(ctx, req.Value, "", 20)
			if err != nil {
				return nil, err
			}
			dramas = result.Items
		} else {
			channels, err := p.renren.Categories(ctx)
			if err != nil {
				return nil, err
			}
			if len(channels) == 0 {
				return []card{}, nil
			}
			position := channels[0].Position
			for _, channel := range channels {
				if channel.Position != "" && (req.Value == "" || req.Value == channel.Position) {
					position = channel.Position
					break
				}
			}
			result, err := p.renren.HomePage(ctx, position, req.Page+1)
			if err != nil {
				return nil, err
			}
			for _, section := range result.Sections {
				dramas = append(dramas, section.Items...)
			}
		}
		return renrenCards(dramas), nil
	case "channels":
		channels, err := p.renren.Categories(ctx)
		result := make([]card, 0, len(channels))
		for _, channel := range channels {
			if channel.Position != "" {
				result = append(result, card{ID: channel.Position, Desc: channel.Name})
			}
		}
		return result, err
	case "boards":
		groups, err := p.renren.RankHome(ctx)
		var result []card
		for _, group := range groups {
			for _, board := range group.Boards {
				result = append(result, card{ID: strconv.FormatInt(board.ID, 10), Desc: board.Name, Author: group.Name})
			}
		}
		return result, err
	case "ranking":
		id, err := strconv.ParseInt(req.Value, 10, 64)
		if err != nil || id < 1 {
			return nil, errors.New("无效的榜单编号")
		}
		result, err := p.renren.RankList(ctx, id, req.Page+1, 20)
		return renrenCards(result.Items), err
	case "episodes":
		result, err := p.renren.DramaPage(ctx, req.Value, "SD", false)
		if err != nil {
			return nil, err
		}
		cards := make([]card, 0, len(result.Episodes))
		for _, item := range result.Episodes {
			if item.SID != "" {
				title := fmt.Sprintf("第 %d 集", item.EpisodeNo)
				if strings.TrimSpace(item.Title) != "" {
					title += " · " + item.Title
				}
				cards = append(cards, card{ID: req.Value + "/" + item.SID, Desc: title, Author: item.FeeMode})
			}
		}
		return cards, nil
	case "play":
		drama, episode, found := strings.Cut(req.Value, "/")
		if !found || drama == "" || episode == "" {
			return nil, errors.New("无效的分集编号")
		}
		result, err := p.renren.ResolvePlay(ctx, drama, episode, "SD", false)
		if err != nil {
			return nil, err
		}
		return card{ID: req.Value, PlayURL: result.URL, Headers: result.Headers}, nil
	default:
		return nil, errors.New("该平台不支持此操作")
	}
}

func (p *providers) youtubeRequest(ctx context.Context, req request) (any, error) {
	switch req.Method {
	case "auth":
		return p.youtube.HasSession(), nil
	case "qr":
		return p.youtube.StartDeviceLogin(ctx)
	case "qrstatus":
		return p.youtube.PollDeviceLogin(ctx, req.Value)
	case "signout":
		return true, p.youtube.Logout()
	case "topics":
		cards := make([]card, 0, len(yt.ExploreChannels))
		for _, topic := range yt.ExploreChannels {
			cards = append(cards, card{ID: topic.ID, Desc: topic.Name})
		}
		return cards, nil
	case "feed", "search", "topic", "live", "subscriptions", "library":
		var result yt.FeedPage
		var err error
		switch req.Method {
		case "search":
			result, err = p.youtube.Search(ctx, req.Value, "")
		case "topic":
			result, err = p.youtube.TopicFeed(ctx, req.Value, "")
		case "live":
			result, err = p.youtube.TopicFeed(ctx, yt.LiveChannelID, "")
		case "subscriptions":
			result, err = p.youtube.Subscriptions(ctx, "")
		case "library":
			if req.Value != yt.BrowseHistory && req.Value != yt.BrowseWatchLater && req.Value != yt.BrowseLiked {
				return nil, errors.New("未知的账号栏目")
			}
			result, err = p.youtube.LibraryFeed(ctx, req.Value, "")
		default:
			result, err = p.youtube.Home(ctx, "")
		}
		if err != nil {
			return nil, err
		}
		cards := make([]card, 0, len(result.Items))
		for _, item := range result.Items {
			cards = append(cards, card{ID: item.ID, Desc: item.Title, Author: item.Author, Cover: item.Cover, Duration: time.Duration(item.DurationSec) * time.Second})
		}
		return cards, nil
	case "play":
		result, err := p.youtube.Watch(ctx, req.Value)
		if err != nil {
			return nil, err
		}
		if result.HLSManifestURL != "" {
			if p.youtubeProxy != "" {
				return p.exposeStream(result.HLSManifestURL, media.StreamOptions{Headers: p.youtube.MediaHeaders(), Client: p.youtube.MediaClient()}, true)
			}
			return card{ID: req.Value, PlayURL: result.HLSManifestURL, Mime: "application/x-mpegURL", Headers: p.youtube.MediaHeaders()}, nil
		}
		var direct []yt.Format
		for _, format := range result.Formats {
			if format.URL == "" {
				continue
			}
			if format.IsVideo && format.IsAudio {
				if p.youtubeProxy != "" {
					return p.exposeStream(format.URL, media.StreamOptions{Headers: p.youtube.MediaHeaders(), Client: p.youtube.MediaClient()}, false)
				}
				return card{ID: req.Value, PlayURL: format.URL, Mime: "video/mp4", Headers: p.youtube.MediaHeaders()}, nil
			}
			direct = append(direct, format)
		}
		video, audio := yt.PickFormats(direct, 1080, true, false)
		if video != nil && audio != nil && p.youtubeProxy == "" {
			return card{ID: req.Value, PlayURL: video.URL, AudioURL: audio.URL, Headers: p.youtube.MediaHeaders()}, nil
		}
		if result.PlayabilityErr != "" {
			return nil, errors.New(result.PlayabilityErr)
		}
		if result.ServerABRURL != "" && len(result.UstreamerConfig) != 0 {
			video, audio := yt.PickFormats(result.Formats, 1080, true, false)
			if video != nil {
				settings := &media.SABRSource{VideoID: result.VideoID, StreamingURL: result.ServerABRURL,
					UstreamerConfig: result.UstreamerConfig, ClientNameID: 1, ClientVersion: result.ClientVersion,
					Video: sabrTrack(*video), Duration: time.Duration(result.Detail.DurationSec) * time.Second, Live: result.IsLive}
				if audio != nil {
					track := sabrTrack(*audio)
					settings.Audio = &track
				}
				return p.exposeStream("", media.StreamOptions{Headers: p.youtube.MediaHeaders(), Client: p.youtube.MediaClient(), SABR: settings}, result.IsLive)
			}
		}
		return nil, errors.New("该视频需要平台登录或尚未适配的分轨播放")
	default:
		return nil, errors.New("该平台不支持此操作")
	}
}

func sabrTrack(format yt.Format) media.SABRTrack {
	return media.SABRTrack{Itag: format.Itag, LastModified: format.LastModified, Xtags: format.Xtags,
		MimeType: format.MimeType, Codecs: format.Codecs, Width: format.Width, Height: format.Height,
		FPS: format.FPS, Bitrate: format.Bitrate, AudioChannels: format.AudioChannels,
		AudioTrackID: format.AudioTrackID, IsHDR: format.IsHDR, IsDRC: format.IsDRC}
}
