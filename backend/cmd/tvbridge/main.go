// tvbridge exposes the upstream Douyin client through a line-oriented local pipe.
package main

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"strconv"
	"strings"
	"time"

	"douyin/internal/dy"
)

type request struct {
	Mode   string `json:"mode"`
	Method string `json:"method"`
	Value  string `json:"value"`
	Page   int    `json:"page"`
	Proxy  string `json:"proxy"`
}

type response struct {
	Data  any    `json:"data,omitempty"`
	Error string `json:"error,omitempty"`
}

type server struct {
	client    *dy.Client
	providers providers
}

func (s *server) handle(req request) (any, error) {
	if req.Method == "info" {
		return "mydouyin-tv-bridge/1", nil
	}
	if req.Page < 0 || req.Page > 25 || len(req.Value) > 512 || len(req.Proxy) > 512 {
		return nil, errors.New("请求参数超出范围")
	}
	if req.Mode != "" && req.Mode != "douyin" {
		return s.providers.handle(req)
	}
	if s.client == nil {
		client, err := dy.New()
		if err != nil {
			return nil, errors.New("无法初始化抖音会话")
		}
		s.client = client
	}
	client := s.client
	switch req.Method {
	case "feed":
		return client.Feed()
	case "categories":
		return dy.Tabs, nil
	case "picks":
		category, err := strconv.Atoi(req.Value)
		if err != nil || category < 0 {
			return nil, errors.New("分类编号无效")
		}
		return page(client.Picks(category), req.Page)
	case "search":
		value := strings.TrimSpace(req.Value)
		if value == "" {
			return nil, errors.New("请输入搜索内容")
		}
		return page(client.Search(value), req.Page)
	case "detail":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的视频编号")
		}
		return client.Video(req.Value)
	case "comments":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的视频编号")
		}
		return page(client.Comments(req.Value), req.Page)
	case "related":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的视频编号")
		}
		return page(client.Related(req.Value), req.Page)
	case "live":
		return page(client.LiveRooms(), req.Page)
	case "room":
		if !isPositiveID(req.Value) {
			return nil, errors.New("无效的直播间编号")
		}
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		return client.LiveRoom(ctx, req.Value)
	default:
		return nil, errors.New("无法处理该请求")
	}
}

func isPositiveID(id string) bool {
	value, err := strconv.ParseUint(id, 10, 64)
	return err == nil && value > 0
}

func page[T any](next dy.Pager[T], index int) ([]T, error) {
	for i := 0; ; i++ {
		items, err := next()
		if err != nil || i >= index || len(items) == 0 {
			return items, err
		}
	}
}

func serve(in io.Reader, out io.Writer) error {
	scan := bufio.NewScanner(in)
	enc := json.NewEncoder(out)
	s := &server{}
	for scan.Scan() {
		var req request
		var reply response
		if err := json.Unmarshal(scan.Bytes(), &req); err != nil {
			reply.Error = "请求格式无效"
		} else {
			data, err := s.handle(req)
			if err != nil {
				reply.Error = "平台请求失败"
				if errors.Is(err, dy.ErrVerify) {
					reply.Error = "抖音要求在受支持的登录流程中完成验证"
				} else if message := err.Error(); len(message) < 180 && !strings.Contains(message, "://") {
					reply.Error = message
				}
			} else {
				reply.Data = data
			}
		}
		if err := enc.Encode(reply); err != nil {
			return err
		}
	}
	return scan.Err()
}

func main() {
	if err := serve(os.Stdin, os.Stdout); err != nil {
		fmt.Fprintln(os.Stderr, "bridge:", err)
		os.Exit(1)
	}
}
