; Disassembly excerpts of LIERO.EXE (Liero v1.33, Borland Turbo Pascal 7.0 16-bit real-mode MZ)
; Generated via: objdump -b binary -m i8086 -D -M intel seg0000.bin
; Binary SHA256: e45653ab0f915238f7394b2846b70288d0cc35a2595debc2a49502078398c7d1

; === Entry Point (0000:e4a7 -> calls TP7 System init 14dd:0000) (seg 0000:e4a7..e520, file 0x0fc17..0x0fc90) ===
    e4aa:	dd 14                	fst    QWORD PTR [si]
    e4ac:	9a 48 05 dd 14       	call   0x14dd:0x548
    e4b1:	9a 5f 13 5c 13       	call   0x135c:0x135f
    e4b6:	9a f0 01 a2 0e       	call   0xea2:0x1f0
    e4bb:	55                   	push   bp
    e4bc:	89 e5                	mov    bp,sp
    e4be:	b8 20 00             	mov    ax,0x20
    e4c1:	9a 30 05 dd 14       	call   0x14dd:0x530
    e4c6:	83 ec 20             	sub    sp,0x20
    e4c9:	9a 59 01 9c 14       	call   0x149c:0x159
    e4ce:	c6 06 e0 65 00       	mov    BYTE PTR ds:0x65e0,0x0
    e4d3:	eb 04                	jmp    0xe4d9
    e4d5:	fe 06 e0 65          	inc    BYTE PTR ds:0x65e0
    e4d9:	b8 00 b8             	mov    ax,0xb800
    e4dc:	50                   	push   ax
    e4dd:	a0 e0 65             	mov    al,ds:0x65e0
    e4e0:	30 e4                	xor    ah,ah
    e4e2:	d1 e0                	shl    ax,1
    e4e4:	40                   	inc    ax
    e4e5:	8b f8                	mov    di,ax
    e4e7:	07                   	pop    es
    e4e8:	26 c6 05 40          	mov    BYTE PTR es:[di],0x40
    e4ec:	80 3e e0 65 4f       	cmp    BYTE PTR ds:0x65e0,0x4f
    e4f1:	75 e2                	jne    0xe4d5
    e4f3:	6a 00                	push   0x0
    e4f5:	6a 00                	push   0x0
    e4f7:	bf f0 e3             	mov    di,0xe3f0
    e4fa:	0e                   	push   cs
    e4fb:	57                   	push   di
    e4fc:	9a 37 00 9c 14       	call   0x149c:0x37
    e501:	bf 28 65             	mov    di,0x6528
    e504:	1e                   	push   ds
    e505:	57                   	push   di
    e506:	9a b9 02 dd 14       	call   0x14dd:0x2b9
    e50b:	68 00 fa             	push   0xfa00
    e50e:	9a 8a 02 dd 14       	call   0x14dd:0x28a
    e513:	a3 84 66             	mov    ds:0x6684,ax
    e516:	89 16 86 66          	mov    WORD PTR ds:0x6686,dx
    e51a:	68 40 c9             	push   0xc940
    e51d:	9a 8a 02 dd 14       	call   0x14dd:0x28a

; === Worm Jump Force & Ninja Rope Launch (JumpForce=56064 @ 0x3327, NRInitialLength=4000 @ 0x32d7) (seg 0000:1b40..1bd0, file 0x032b0..0x03340) ===
    1b43:	c1 e7 03             	shl    di,0x3
    1b46:	8b 85 a2 15          	mov    ax,WORD PTR [di+0x15a2]
    1b4a:	8b 95 a4 15          	mov    dx,WORD PTR [di+0x15a4]
    1b4e:	b9 02 00             	mov    cx,0x2
    1b51:	31 db                	xor    bx,bx
    1b53:	9a 7c 3e dd 14       	call   0x14dd:0x3e7c
    1b58:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    1b5b:	26 89 45 1a          	mov    WORD PTR es:[di+0x1a],ax
    1b5f:	26 89 55 1c          	mov    WORD PTR es:[di+0x1c],dx
    1b63:	26 c7 45 26 a0 0f    	mov    WORD PTR es:[di+0x26],0xfa0
    1b69:	26 c7 45 28 00 00    	mov    WORD PTR es:[di+0x28],0x0
    1b6f:	6b 7e fe 07          	imul   di,WORD PTR [bp-0x2],0x7
    1b73:	8a 85 26 67          	mov    al,BYTE PTR [di+0x6726]
    1b77:	30 e4                	xor    ah,ah
    1b79:	8b f8                	mov    di,ax
    1b7b:	c6 85 3b 78 00       	mov    BYTE PTR [di+0x783b],0x0
    1b80:	eb 4d                	jmp    0x1bcf
    1b82:	6b 7e fe 07          	imul   di,WORD PTR [bp-0x2],0x7
    1b86:	8a 85 26 67          	mov    al,BYTE PTR [di+0x6726]
    1b8a:	30 e4                	xor    ah,ah
    1b8c:	8b f8                	mov    di,ax
    1b8e:	80 bd 3b 78 00       	cmp    BYTE PTR [di+0x783b],0x0
    1b93:	74 31                	je     0x1bc6
    1b95:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    1b98:	26 c6 45 0c 00       	mov    BYTE PTR es:[di+0xc],0x0
    1b9d:	26 c6 85 9c 00 00    	mov    BYTE PTR es:[di+0x9c],0x0
    1ba3:	26 80 bd a4 00 00    	cmp    BYTE PTR es:[di+0xa4],0x0
    1ba9:	76 19                	jbe    0x1bc4
    1bab:	26 80 bd 93 00 00    	cmp    BYTE PTR es:[di+0x93],0x0
    1bb1:	74 11                	je     0x1bc4
    1bb3:	26 81 6d 34 00 db    	sub    WORD PTR es:[di+0x34],0xdb00
    1bb9:	26 83 5d 36 00       	sbb    WORD PTR es:[di+0x36],0x0
    1bbe:	26 c6 85 93 00 00    	mov    BYTE PTR es:[di+0x93],0x0
    1bc4:	eb 09                	jmp    0x1bcf
    1bc6:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    1bc9:	26 c6 85 93 00 01    	mov    BYTE PTR es:[di+0x93],0x1
    1bcf:	c7 46 fa 01 00       	mov    WORD PTR [bp-0x6],0x1

; === Worm Gravity & Bounce Physics (WormGravity=1500 @ 0x3bde, WormFric=89/100 @ 0x39bd) (seg 0000:2240..2480, file 0x039b0..0x03bf0) ===
    2242:	76 27                	jbe    0x226b
    2244:	26 8b 45 30          	mov    ax,WORD PTR es:[di+0x30]
    2248:	26 8b 55 32          	mov    dx,WORD PTR es:[di+0x32]
    224c:	b9 59 00             	mov    cx,0x59
    224f:	31 db                	xor    bx,bx
    2251:	9a 80 3d dd 14       	call   0x14dd:0x3d80
    2256:	b9 64 00             	mov    cx,0x64
    2259:	31 db                	xor    bx,bx
    225b:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    2260:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2263:	26 89 45 30          	mov    WORD PTR es:[di+0x30],ax
    2267:	26 89 55 32          	mov    WORD PTR es:[di+0x32],dx
    226b:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    226e:	26 83 7d 32 00       	cmp    WORD PTR es:[di+0x32],0x0
    2273:	7f 09                	jg     0x227e
    2275:	7c 71                	jl     0x22e8
    2277:	26 83 7d 30 00       	cmp    WORD PTR es:[di+0x30],0x0
    227c:	76 6a                	jbe    0x22e8
    227e:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2281:	26 80 bd a3 00 00    	cmp    BYTE PTR es:[di+0xa3],0x0
    2287:	76 5f                	jbe    0x22e8
    2289:	26 83 7d 32 00       	cmp    WORD PTR es:[di+0x32],0x0
    228e:	7f 0a                	jg     0x229a
    2290:	7c 49                	jl     0x22db
    2292:	26 81 7d 30 00 d0    	cmp    WORD PTR es:[di+0x30],0xd000
    2298:	76 41                	jbe    0x22db
    229a:	80 3e b8 04 00       	cmp    BYTE PTR ds:0x4b8,0x0
    229f:	74 11                	je     0x22b2
    22a1:	ff 36 72 67          	push   WORD PTR ds:0x6772
    22a5:	ff 36 70 67          	push   WORD PTR ds:0x6770
    22a9:	6a 0f                	push   0xf
    22ab:	6a 00                	push   0x0
    22ad:	9a 5c 09 5c 13       	call   0x135c:0x95c
    22b2:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    22b5:	26 8b 45 30          	mov    ax,WORD PTR es:[di+0x30]
    22b9:	26 8b 55 32          	mov    dx,WORD PTR es:[di+0x32]
    22bd:	f7 d2                	not    dx
    22bf:	f7 d8                	neg    ax
    22c1:	83 da ff             	sbb    dx,0xffff
    22c4:	b9 03 00             	mov    cx,0x3
    22c7:	31 db                	xor    bx,bx
    22c9:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    22ce:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    22d1:	26 89 45 30          	mov    WORD PTR es:[di+0x30],ax
    22d5:	26 89 55 32          	mov    WORD PTR es:[di+0x32],dx
    22d9:	eb 0d                	jmp    0x22e8
    22db:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    22de:	31 c0                	xor    ax,ax
    22e0:	26 89 45 30          	mov    WORD PTR es:[di+0x30],ax
    22e4:	26 89 45 32          	mov    WORD PTR es:[di+0x32],ax
    22e8:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    22eb:	26 83 7d 32 00       	cmp    WORD PTR es:[di+0x32],0x0
    22f0:	7c 09                	jl     0x22fb
    22f2:	7f 71                	jg     0x2365
    22f4:	26 83 7d 30 00       	cmp    WORD PTR es:[di+0x30],0x0
    22f9:	73 6a                	jae    0x2365
    22fb:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    22fe:	26 80 bd a5 00 00    	cmp    BYTE PTR es:[di+0xa5],0x0
    2304:	76 5f                	jbe    0x2365
    2306:	26 83 7d 32 ff       	cmp    WORD PTR es:[di+0x32],0xffff
    230b:	7c 0a                	jl     0x2317
    230d:	7f 49                	jg     0x2358
    230f:	26 81 7d 30 00 30    	cmp    WORD PTR es:[di+0x30],0x3000
    2315:	73 41                	jae    0x2358
    2317:	80 3e b8 04 00       	cmp    BYTE PTR ds:0x4b8,0x0
    231c:	74 11                	je     0x232f
    231e:	ff 36 72 67          	push   WORD PTR ds:0x6772
    2322:	ff 36 70 67          	push   WORD PTR ds:0x6770
    2326:	6a 0f                	push   0xf
    2328:	6a 00                	push   0x0
    232a:	9a 5c 09 5c 13       	call   0x135c:0x95c
    232f:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2332:	26 8b 45 30          	mov    ax,WORD PTR es:[di+0x30]
    2336:	26 8b 55 32          	mov    dx,WORD PTR es:[di+0x32]
    233a:	f7 d2                	not    dx
    233c:	f7 d8                	neg    ax
    233e:	83 da ff             	sbb    dx,0xffff
    2341:	b9 03 00             	mov    cx,0x3
    2344:	31 db                	xor    bx,bx
    2346:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    234b:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    234e:	26 89 45 30          	mov    WORD PTR es:[di+0x30],ax
    2352:	26 89 55 32          	mov    WORD PTR es:[di+0x32],dx
    2356:	eb 0d                	jmp    0x2365
    2358:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    235b:	31 c0                	xor    ax,ax
    235d:	26 89 45 30          	mov    WORD PTR es:[di+0x30],ax
    2361:	26 89 45 32          	mov    WORD PTR es:[di+0x32],ax
    2365:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2368:	26 83 7d 36 00       	cmp    WORD PTR es:[di+0x36],0x0
    236d:	7f 09                	jg     0x2378
    236f:	7c 71                	jl     0x23e2
    2371:	26 83 7d 34 00       	cmp    WORD PTR es:[di+0x34],0x0
    2376:	76 6a                	jbe    0x23e2
    2378:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    237b:	26 80 bd a4 00 00    	cmp    BYTE PTR es:[di+0xa4],0x0
    2381:	76 5f                	jbe    0x23e2
    2383:	26 83 7d 36 00       	cmp    WORD PTR es:[di+0x36],0x0
    2388:	7f 0a                	jg     0x2394
    238a:	7c 49                	jl     0x23d5
    238c:	26 81 7d 34 00 d0    	cmp    WORD PTR es:[di+0x34],0xd000
    2392:	76 41                	jbe    0x23d5
    2394:	80 3e b8 04 00       	cmp    BYTE PTR ds:0x4b8,0x0
    2399:	74 11                	je     0x23ac
    239b:	ff 36 72 67          	push   WORD PTR ds:0x6772
    239f:	ff 36 70 67          	push   WORD PTR ds:0x6770
    23a3:	6a 0f                	push   0xf
    23a5:	6a 00                	push   0x0
    23a7:	9a 5c 09 5c 13       	call   0x135c:0x95c
    23ac:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    23af:	26 8b 45 34          	mov    ax,WORD PTR es:[di+0x34]
    23b3:	26 8b 55 36          	mov    dx,WORD PTR es:[di+0x36]
    23b7:	f7 d2                	not    dx
    23b9:	f7 d8                	neg    ax
    23bb:	83 da ff             	sbb    dx,0xffff
    23be:	b9 03 00             	mov    cx,0x3
    23c1:	31 db                	xor    bx,bx
    23c3:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    23c8:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    23cb:	26 89 45 34          	mov    WORD PTR es:[di+0x34],ax
    23cf:	26 89 55 36          	mov    WORD PTR es:[di+0x36],dx
    23d3:	eb 0d                	jmp    0x23e2
    23d5:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    23d8:	31 c0                	xor    ax,ax
    23da:	26 89 45 34          	mov    WORD PTR es:[di+0x34],ax
    23de:	26 89 45 36          	mov    WORD PTR es:[di+0x36],ax
    23e2:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    23e5:	26 83 7d 36 00       	cmp    WORD PTR es:[di+0x36],0x0
    23ea:	7c 09                	jl     0x23f5
    23ec:	7f 71                	jg     0x245f
    23ee:	26 83 7d 34 00       	cmp    WORD PTR es:[di+0x34],0x0
    23f3:	73 6a                	jae    0x245f
    23f5:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    23f8:	26 80 bd a2 00 00    	cmp    BYTE PTR es:[di+0xa2],0x0
    23fe:	76 5f                	jbe    0x245f
    2400:	26 83 7d 36 ff       	cmp    WORD PTR es:[di+0x36],0xffff
    2405:	7c 0a                	jl     0x2411
    2407:	7f 49                	jg     0x2452
    2409:	26 81 7d 34 00 30    	cmp    WORD PTR es:[di+0x34],0x3000
    240f:	73 41                	jae    0x2452
    2411:	80 3e b8 04 00       	cmp    BYTE PTR ds:0x4b8,0x0
    2416:	74 11                	je     0x2429
    2418:	ff 36 72 67          	push   WORD PTR ds:0x6772
    241c:	ff 36 70 67          	push   WORD PTR ds:0x6770
    2420:	6a 0f                	push   0xf
    2422:	6a 00                	push   0x0
    2424:	9a 5c 09 5c 13       	call   0x135c:0x95c
    2429:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    242c:	26 8b 45 34          	mov    ax,WORD PTR es:[di+0x34]
    2430:	26 8b 55 36          	mov    dx,WORD PTR es:[di+0x36]
    2434:	f7 d2                	not    dx
    2436:	f7 d8                	neg    ax
    2438:	83 da ff             	sbb    dx,0xffff
    243b:	b9 03 00             	mov    cx,0x3
    243e:	31 db                	xor    bx,bx
    2440:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    2445:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2448:	26 89 45 34          	mov    WORD PTR es:[di+0x34],ax
    244c:	26 89 55 36          	mov    WORD PTR es:[di+0x36],dx
    2450:	eb 0d                	jmp    0x245f
    2452:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2455:	31 c0                	xor    ax,ax
    2457:	26 89 45 34          	mov    WORD PTR es:[di+0x34],ax
    245b:	26 89 45 36          	mov    WORD PTR es:[di+0x36],ax
    245f:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2462:	26 80 bd a4 00 00    	cmp    BYTE PTR es:[di+0xa4],0x0
    2468:	75 0b                	jne    0x2475
    246a:	26 81 45 34 dc 05    	add    WORD PTR es:[di+0x34],0x5dc
    2470:	26 83 55 36 00       	adc    WORD PTR es:[di+0x36],0x0
    2475:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2478:	26 83 7d 32 00       	cmp    WORD PTR es:[di+0x32],0x0
    247d:	7f 0d                	jg     0x248c
    247f:	7c 07                	jl     0x2488

; === Worm Walk Acceleration & Max Velocity (WalkVel=3000, MaxVel=+/-29184 @ 0x3f83..0x4020) (seg 0000:2800..28c0, file 0x03f70..0x04030) ===
    2801:	30 e4                	xor    ah,ah
    2803:	8b f8                	mov    di,ax
    2805:	80 bd 3b 78 00       	cmp    BYTE PTR [di+0x783b],0x0
    280a:	74 5b                	je     0x2867
    280c:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    280f:	26 83 7d 32 ff       	cmp    WORD PTR es:[di+0x32],0xffff
    2814:	7f 0a                	jg     0x2820
    2816:	7c 16                	jl     0x282e
    2818:	26 81 7d 30 00 8e    	cmp    WORD PTR es:[di+0x30],0x8e00
    281e:	76 0e                	jbe    0x282e
    2820:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2823:	26 81 6d 30 b8 0b    	sub    WORD PTR es:[di+0x30],0xbb8
    2829:	26 83 5d 32 00       	sbb    WORD PTR es:[di+0x32],0x0
    282e:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2831:	26 80 bd 9b 00 00    	cmp    BYTE PTR es:[di+0x9b],0x0
    2837:	74 25                	je     0x285e
    2839:	31 c0                	xor    ax,ax
    283b:	26 89 45 58          	mov    WORD PTR es:[di+0x58],ax
    283f:	26 89 45 5a          	mov    WORD PTR es:[di+0x5a],ax
    2843:	26 83 7d 56 40       	cmp    WORD PTR es:[di+0x56],0x40
    2848:	7e 0b                	jle    0x2855
    284a:	b8 80 00             	mov    ax,0x80
    284d:	26 2b 45 56          	sub    ax,WORD PTR es:[di+0x56]
    2851:	26 89 45 56          	mov    WORD PTR es:[di+0x56],ax
    2855:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2858:	26 c6 85 9b 00 00    	mov    BYTE PTR es:[di+0x9b],0x0
    285e:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2861:	26 c6 85 9d 00 01    	mov    BYTE PTR es:[di+0x9d],0x1
    2867:	6b 7e fe 07          	imul   di,WORD PTR [bp-0x2],0x7
    286b:	8a 85 22 67          	mov    al,BYTE PTR [di+0x6722]
    286f:	30 e4                	xor    ah,ah
    2871:	8b f8                	mov    di,ax
    2873:	80 bd 3b 78 00       	cmp    BYTE PTR [di+0x783b],0x0
    2878:	75 6e                	jne    0x28e8
    287a:	6b 7e fe 07          	imul   di,WORD PTR [bp-0x2],0x7
    287e:	8a 85 23 67          	mov    al,BYTE PTR [di+0x6723]
    2882:	30 e4                	xor    ah,ah
    2884:	8b f8                	mov    di,ax
    2886:	80 bd 3b 78 00       	cmp    BYTE PTR [di+0x783b],0x0
    288b:	74 5b                	je     0x28e8
    288d:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    2890:	26 83 7d 32 00       	cmp    WORD PTR es:[di+0x32],0x0
    2895:	7c 0a                	jl     0x28a1
    2897:	7f 16                	jg     0x28af
    2899:	26 81 7d 30 00 72    	cmp    WORD PTR es:[di+0x30],0x7200
    289f:	73 0e                	jae    0x28af
    28a1:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    28a4:	26 81 45 30 b8 0b    	add    WORD PTR es:[di+0x30],0xbb8
    28aa:	26 83 55 32 00       	adc    WORD PTR es:[di+0x32],0x0
    28af:	c4 7e d4             	les    di,DWORD PTR [bp-0x2c]
    28b2:	26 80 bd 9b 00 00    	cmp    BYTE PTR es:[di+0x9b],0x0
    28b8:	75 25                	jne    0x28df
    28ba:	31 c0                	xor    ax,ax
    28bc:	26 89 45 58          	mov    WORD PTR es:[di+0x58],ax
    28c0:	26 89 45 5a          	mov    WORD PTR es:[di+0x5a],ax

; === Ninja Rope Attach & Force Physics (NRAttachLength=450 @ 0xa679, NinjaropeGravity=1000 @ 0xa895) (seg 0000:8ef0..91c0, file 0x0a660..0x0a930) ===
    8ef0:	26 89 45 2a          	mov    WORD PTR es:[di+0x2a],ax
    8ef4:	26 89 55 2c          	mov    WORD PTR es:[di+0x2c],dx
    8ef8:	26 80 7d 0c 00       	cmp    BYTE PTR es:[di+0xc],0x0
    8efd:	75 17                	jne    0x8f16
    8eff:	31 c0                	xor    ax,ax
    8f01:	26 89 45 2e          	mov    WORD PTR es:[di+0x2e],ax
    8f05:	26 c7 45 26 c2 01    	mov    WORD PTR es:[di+0x26],0x1c2
    8f0b:	26 c7 45 28 00 00    	mov    WORD PTR es:[di+0x28],0x0
    8f11:	26 c6 45 0c 01       	mov    BYTE PTR es:[di+0xc],0x1
    8f16:	8b 46 f4             	mov    ax,WORD PTR [bp-0xc]
    8f19:	8b 56 f6             	mov    dx,WORD PTR [bp-0xa]
    8f1c:	f7 d2                	not    dx
    8f1e:	f7 d8                	neg    ax
    8f20:	83 da ff             	sbb    dx,0xffff
    8f23:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8f26:	26 8b 4d 2a          	mov    cx,WORD PTR es:[di+0x2a]
    8f2a:	26 8b 5d 2c          	mov    bx,WORD PTR es:[di+0x2c]
    8f2e:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    8f33:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8f36:	26 89 45 1e          	mov    WORD PTR es:[di+0x1e],ax
    8f3a:	26 89 55 20          	mov    WORD PTR es:[di+0x20],dx
    8f3e:	8b 46 f8             	mov    ax,WORD PTR [bp-0x8]
    8f41:	8b 56 fa             	mov    dx,WORD PTR [bp-0x6]
    8f44:	f7 d2                	not    dx
    8f46:	f7 d8                	neg    ax
    8f48:	83 da ff             	sbb    dx,0xffff
    8f4b:	26 8b 4d 2a          	mov    cx,WORD PTR es:[di+0x2a]
    8f4f:	26 8b 5d 2c          	mov    bx,WORD PTR es:[di+0x2c]
    8f53:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    8f58:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8f5b:	26 89 45 22          	mov    WORD PTR es:[di+0x22],ax
    8f5f:	26 89 55 24          	mov    WORD PTR es:[di+0x24],dx
    8f63:	26 8b 45 2a          	mov    ax,WORD PTR es:[di+0x2a]
    8f67:	26 8b 55 2c          	mov    dx,WORD PTR es:[di+0x2c]
    8f6b:	26 3b 55 28          	cmp    dx,WORD PTR es:[di+0x28]
    8f6f:	7f 08                	jg     0x8f79
    8f71:	7c 42                	jl     0x8fb5
    8f73:	26 3b 45 26          	cmp    ax,WORD PTR es:[di+0x26]
    8f77:	76 3c                	jbe    0x8fb5
    8f79:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8f7c:	26 8b 4d 1e          	mov    cx,WORD PTR es:[di+0x1e]
    8f80:	26 8b 5d 20          	mov    bx,WORD PTR es:[di+0x20]
    8f84:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    8f89:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    8f8d:	03 f8                	add    di,ax
    8f8f:	26 01 4d 30          	add    WORD PTR es:[di+0x30],cx
    8f93:	26 11 5d 32          	adc    WORD PTR es:[di+0x32],bx
    8f97:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8f9a:	26 8b 4d 22          	mov    cx,WORD PTR es:[di+0x22]
    8f9e:	26 8b 5d 24          	mov    bx,WORD PTR es:[di+0x24]
    8fa2:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    8fa7:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    8fab:	03 f8                	add    di,ax
    8fad:	26 01 4d 34          	add    WORD PTR es:[di+0x34],cx
    8fb1:	26 11 5d 36          	adc    WORD PTR es:[di+0x36],bx
    8fb5:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    8fba:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    8fbe:	03 f8                	add    di,ax
    8fc0:	26 8b 45 30          	mov    ax,WORD PTR es:[di+0x30]
    8fc4:	26 8b 55 32          	mov    dx,WORD PTR es:[di+0x32]
    8fc8:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8fcb:	26 89 45 16          	mov    WORD PTR es:[di+0x16],ax
    8fcf:	26 89 55 18          	mov    WORD PTR es:[di+0x18],dx
    8fd3:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    8fd8:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    8fdc:	03 f8                	add    di,ax
    8fde:	26 8b 45 34          	mov    ax,WORD PTR es:[di+0x34]
    8fe2:	26 8b 55 36          	mov    dx,WORD PTR es:[di+0x36]
    8fe6:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    8fe9:	26 89 45 1a          	mov    WORD PTR es:[di+0x1a],ax
    8fed:	26 89 55 1c          	mov    WORD PTR es:[di+0x1c],dx
    8ff1:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    8ff6:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    8ffa:	03 f8                	add    di,ax
    8ffc:	26 8b 45 06          	mov    ax,WORD PTR es:[di+0x6]
    9000:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9003:	26 89 45 10          	mov    WORD PTR es:[di+0x10],ax
    9007:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    900c:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    9010:	03 f8                	add    di,ax
    9012:	26 8b 45 0a          	mov    ax,WORD PTR es:[di+0xa]
    9016:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9019:	26 89 45 14          	mov    WORD PTR es:[di+0x14],ax
    901d:	eb 08                	jmp    0x9027
    901f:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9022:	26 c6 45 0c 00       	mov    BYTE PTR es:[di+0xc],0x0
    9027:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    902a:	26 80 7d 0c 00       	cmp    BYTE PTR es:[di+0xc],0x0
    902f:	75 03                	jne    0x9034
    9031:	e9 ea 00             	jmp    0x911e
    9034:	8b 46 f4             	mov    ax,WORD PTR [bp-0xc]
    9037:	8b 56 f6             	mov    dx,WORD PTR [bp-0xa]
    903a:	26 8b 4d 2a          	mov    cx,WORD PTR es:[di+0x2a]
    903e:	26 8b 5d 2c          	mov    bx,WORD PTR es:[di+0x2c]
    9042:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    9047:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    904a:	26 89 45 1e          	mov    WORD PTR es:[di+0x1e],ax
    904e:	26 89 55 20          	mov    WORD PTR es:[di+0x20],dx
    9052:	8b 46 f8             	mov    ax,WORD PTR [bp-0x8]
    9055:	8b 56 fa             	mov    dx,WORD PTR [bp-0x6]
    9058:	26 8b 4d 2a          	mov    cx,WORD PTR es:[di+0x2a]
    905c:	26 8b 5d 2c          	mov    bx,WORD PTR es:[di+0x2c]
    9060:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    9065:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9068:	26 89 45 22          	mov    WORD PTR es:[di+0x22],ax
    906c:	26 89 55 24          	mov    WORD PTR es:[di+0x24],dx
    9070:	26 8b 45 2a          	mov    ax,WORD PTR es:[di+0x2a]
    9074:	26 8b 55 2c          	mov    dx,WORD PTR es:[di+0x2c]
    9078:	26 3b 55 28          	cmp    dx,WORD PTR es:[di+0x28]
    907c:	7f 08                	jg     0x9086
    907e:	7c 29                	jl     0x90a9
    9080:	26 3b 45 26          	cmp    ax,WORD PTR es:[di+0x26]
    9084:	76 23                	jbe    0x90a9
    9086:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9089:	26 8b 45 1e          	mov    ax,WORD PTR es:[di+0x1e]
    908d:	26 8b 55 20          	mov    dx,WORD PTR es:[di+0x20]
    9091:	26 01 45 30          	add    WORD PTR es:[di+0x30],ax
    9095:	26 11 55 32          	adc    WORD PTR es:[di+0x32],dx
    9099:	26 8b 45 22          	mov    ax,WORD PTR es:[di+0x22]
    909d:	26 8b 55 24          	mov    dx,WORD PTR es:[di+0x24]
    90a1:	26 01 45 34          	add    WORD PTR es:[di+0x34],ax
    90a5:	26 11 55 36          	adc    WORD PTR es:[di+0x36],dx
    90a9:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    90ac:	26 80 7d 0d 00       	cmp    BYTE PTR es:[di+0xd],0x0
    90b1:	74 68                	je     0x911b
    90b3:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    90b8:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    90bc:	03 f8                	add    di,ax
    90be:	26 8b 45 30          	mov    ax,WORD PTR es:[di+0x30]
    90c2:	26 8b 55 32          	mov    dx,WORD PTR es:[di+0x32]
    90c6:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    90c9:	26 89 45 16          	mov    WORD PTR es:[di+0x16],ax
    90cd:	26 89 55 18          	mov    WORD PTR es:[di+0x18],dx
    90d1:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    90d6:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    90da:	03 f8                	add    di,ax
    90dc:	26 8b 45 34          	mov    ax,WORD PTR es:[di+0x34]
    90e0:	26 8b 55 36          	mov    dx,WORD PTR es:[di+0x36]
    90e4:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    90e7:	26 89 45 1a          	mov    WORD PTR es:[di+0x1a],ax
    90eb:	26 89 55 1c          	mov    WORD PTR es:[di+0x1c],dx
    90ef:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    90f4:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    90f8:	03 f8                	add    di,ax
    90fa:	26 8b 45 06          	mov    ax,WORD PTR es:[di+0x6]
    90fe:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9101:	26 89 45 10          	mov    WORD PTR es:[di+0x10],ax
    9105:	69 46 fe aa 00       	imul   ax,WORD PTR [bp-0x2],0xaa
    910a:	c4 3e 70 66          	les    di,DWORD PTR ds:0x6670
    910e:	03 f8                	add    di,ax
    9110:	26 8b 45 0a          	mov    ax,WORD PTR es:[di+0xa]
    9114:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9117:	26 89 45 14          	mov    WORD PTR es:[di+0x14],ax
    911b:	e9 27 01             	jmp    0x9245
    911e:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9121:	26 81 45 1a e8 03    	add    WORD PTR es:[di+0x1a],0x3e8
    9127:	26 83 55 1c 00       	adc    WORD PTR es:[di+0x1c],0x0
    912c:	26 8b 45 0e          	mov    ax,WORD PTR es:[di+0xe]
    9130:	26 8b 55 10          	mov    dx,WORD PTR es:[di+0x10]
    9134:	26 2b 45 04          	sub    ax,WORD PTR es:[di+0x4]
    9138:	26 1b 55 06          	sbb    dx,WORD PTR es:[di+0x6]
    913c:	b9 02 00             	mov    cx,0x2
    913f:	31 db                	xor    bx,bx
    9141:	9a 7c 3e dd 14       	call   0x14dd:0x3e7c
    9146:	b9 03 00             	mov    cx,0x3
    9149:	31 db                	xor    bx,bx
    914b:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    9150:	89 46 f4             	mov    WORD PTR [bp-0xc],ax
    9153:	89 56 f6             	mov    WORD PTR [bp-0xa],dx
    9156:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9159:	26 8b 45 12          	mov    ax,WORD PTR es:[di+0x12]
    915d:	26 8b 55 14          	mov    dx,WORD PTR es:[di+0x14]
    9161:	26 2b 45 08          	sub    ax,WORD PTR es:[di+0x8]
    9165:	26 1b 55 0a          	sbb    dx,WORD PTR es:[di+0xa]
    9169:	b9 02 00             	mov    cx,0x2
    916c:	31 db                	xor    bx,bx
    916e:	9a 7c 3e dd 14       	call   0x14dd:0x3e7c
    9173:	b9 03 00             	mov    cx,0x3
    9176:	31 db                	xor    bx,bx
    9178:	9a bd 3d dd 14       	call   0x14dd:0x3dbd
    917d:	89 46 f8             	mov    WORD PTR [bp-0x8],ax
    9180:	89 56 fa             	mov    WORD PTR [bp-0x6],dx
    9183:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    9186:	26 8b 45 10          	mov    ax,WORD PTR es:[di+0x10]
    918a:	99                   	cwd
    918b:	52                   	push   dx
    918c:	50                   	push   ax
    918d:	26 8b 45 14          	mov    ax,WORD PTR es:[di+0x14]
    9191:	99                   	cwd
    9192:	52                   	push   dx
    9193:	50                   	push   ax
    9194:	26 8b 45 06          	mov    ax,WORD PTR es:[di+0x6]
    9198:	99                   	cwd
    9199:	52                   	push   dx
    919a:	50                   	push   ax
    919b:	26 8b 45 0a          	mov    ax,WORD PTR es:[di+0xa]
    919f:	99                   	cwd
    91a0:	52                   	push   dx
    91a1:	50                   	push   ax
    91a2:	9a 00 00 2c 10       	call   0x102c:0x0
    91a7:	05 01 00             	add    ax,0x1
    91aa:	83 d2 00             	adc    dx,0x0
    91ad:	b9 04 00             	mov    cx,0x4
    91b0:	31 db                	xor    bx,bx
    91b2:	9a 7c 3e dd 14       	call   0x14dd:0x3e7c
    91b7:	c4 7e f0             	les    di,DWORD PTR [bp-0x10]
    91ba:	26 89 45 2a          	mov    WORD PTR es:[di+0x2a],ax
    91be:	26 89 55 2c          	mov    WORD PTR es:[di+0x2c],dx
